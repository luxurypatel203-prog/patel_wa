// Firebase Cloud Messaging (HTTP v1) push notifications for the mobile app.
// Uses pure Node fetch + jsonwebtoken (no extra firebase-admin dependency).
// Sends high-priority data-only messages so Android wakes up even when app is closed.
import fs from 'node:fs'
import jwt from 'jsonwebtoken'
import { config } from './config.js'
import { all, one, run } from './db.js'
import { displayName, previewText } from './resources.js'

const FCM_SCOPE = 'https://www.googleapis.com/auth/firebase.messaging'
const TOKEN_URL = 'https://oauth2.googleapis.com/token'

let cachedCreds = null
let cachedMtime = 0
let accessToken = null
let accessTokenExpiry = 0

function loadServiceAccount() {
  if (config.firebaseServiceAccountJson) {
    try {
      const parsed = JSON.parse(config.firebaseServiceAccountJson)
      if (parsed.project_id && parsed.client_email && parsed.private_key) return parsed
    } catch (e) {
      console.warn('[push] Invalid FIREBASE_SERVICE_ACCOUNT_JSON:', e.message)
    }
  }
  const file = config.firebaseServiceAccountFile
  if (!file || !fs.existsSync(file)) return null
  try {
    const stat = fs.statSync(file)
    if (cachedCreds && cachedMtime === stat.mtimeMs) return cachedCreds
    const parsed = JSON.parse(fs.readFileSync(file, 'utf8'))
    if (!parsed.project_id || !parsed.client_email || !parsed.private_key) return null
    cachedCreds = parsed
    cachedMtime = stat.mtimeMs
    accessToken = null
    accessTokenExpiry = 0
    return cachedCreds
  } catch (e) {
    console.warn('[push] Failed reading Firebase service account file:', e.message)
    return null
  }
}

export function isPushConfigured() {
  return !!loadServiceAccount()
}

async function getAccessToken(creds) {
  if (accessToken && Date.now() < accessTokenExpiry - 60000) return accessToken
  const now = Math.floor(Date.now() / 1000)
  const assertion = jwt.sign(
    { iss: creds.client_email, scope: FCM_SCOPE, aud: TOKEN_URL, iat: now, exp: now + 3600 },
    creds.private_key,
    { algorithm: 'RS256' },
  )
  const res = await fetch(TOKEN_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion,
    }),
    signal: AbortSignal.timeout(15000),
  })
  const data = await res.json().catch(() => ({}))
  if (!res.ok || !data.access_token) {
    throw new Error(`Google OAuth failed (${res.status}): ${data.error_description || data.error || res.statusText}`)
  }
  accessToken = data.access_token
  accessTokenExpiry = Date.now() + (Number(data.expires_in) || 3600) * 1000
  return accessToken
}

async function sendToAllDevices(dataMap, ttlSeconds = 86400) {
  const creds = loadServiceAccount()
  if (!creds) return
  const rows = await all(
    `SELECT dt.id, dt.token FROM device_tokens dt
     JOIN users u ON u.id = dt.user_id
     WHERE u.is_active = 1`,
  )
  if (!rows.length) return

  let token
  try {
    token = await getAccessToken(creds)
  } catch (e) {
    console.error('[push] token error:', e.message)
    return
  }

  const stringData = {}
  for (const [k, v] of Object.entries(dataMap)) {
    if (v !== undefined && v !== null) stringData[k] = String(v)
  }

  const endpoint = `https://fcm.googleapis.com/v1/projects/${creds.project_id}/messages:send`
  await Promise.all(
    rows.map(async (row) => {
      try {
        const res = await fetch(endpoint, {
          method: 'POST',
          headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({
            message: {
              token: row.token,
              data: stringData,
              android: {
                priority: 'HIGH',
                ttl: `${ttlSeconds}s`,
              },
            },
          }),
          signal: AbortSignal.timeout(10000),
        })
        if (!res.ok) {
          const err = await res.json().catch(() => ({}))
          const code = err?.error?.details?.find((d) => d.errorCode)?.errorCode || err?.error?.status || ''
          if (code === 'UNREGISTERED' || code === 'INVALID_ARGUMENT' || res.status === 404) {
            await run('DELETE FROM device_tokens WHERE id = ?', row.id)
          } else {
            console.warn(`[push] FCM error (${res.status}):`, err?.error?.message || res.statusText)
          }
        }
      } catch (e) {
        console.warn('[push] send error:', e.message)
      }
    }),
  )
}

export async function notifyNewMessage(messageId) {
  const m = await one('SELECT * FROM messages WHERE id = ?', messageId)
  if (!m || m.direction !== 'in') return
  const conv = await one('SELECT * FROM conversations WHERE id = ?', m.conversation_id)
  if (!conv) return
  const contact = await one('SELECT * FROM contacts WHERE id = ?', conv.contact_id)
  const senderName = contact ? displayName(contact) : 'WhatsApp Customer'
  const senderPhone = contact ? '+' + contact.wa_id : ''

  await sendToAllDevices({
    type: 'new_message',
    conversationId: conv.id,
    messageId: m.id,
    senderName,
    senderPhone,
    preview: previewText(m).slice(0, 200),
    createdAt: m.created_at,
  }, 86400)
}

export async function notifyIncomingCall(state) {
  if (!state) return
  await sendToAllDevices({
    type: 'incoming_call',
    callId: state.callId,
    conversationId: state.conversationId,
    callerName: state.contact?.display_name || state.contact?.phone || 'WhatsApp Call',
    callerPhone: state.contact?.phone || '',
    startedAt: state.startedAt,
  }, 45)
}

export async function notifyCallEnded(callId, reason = 'ENDED') {
  if (!callId) return
  await sendToAllDevices({
    type: 'call_ended',
    callId,
    reason,
  }, 30)
}
