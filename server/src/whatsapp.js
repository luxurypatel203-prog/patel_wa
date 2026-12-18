// WhatsApp Business Cloud API (Meta Graph API) client.
import fs from 'node:fs'
import { config } from './config.js'

const wa = config.whatsapp
const base = () => `${wa.baseUrl}/${wa.apiVersion}`

function ensureConfigured() {
  if (!wa.token || !wa.phoneNumberId) {
    throw new Error('WhatsApp is not configured. Set WHATSAPP_TOKEN and WHATSAPP_PHONE_NUMBER_ID in server/settings.env')
  }
}

async function call(url, options = {}, attempt = 0) {
  ensureConfigured()
  let res
  try {
    res = await fetch(url, {
      ...options,
      headers: { Authorization: `Bearer ${wa.token}`, ...(options.headers || {}) },
      signal: AbortSignal.timeout(30000),
    })
  } catch (e) {
    if (attempt < 2) return call(url, options, attempt + 1)
    throw new Error(`WhatsApp API not reachable: ${e.message}`)
  }
  if (res.status >= 500 && attempt < 2) return call(url, options, attempt + 1)
  return res
}

async function json(res) {
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    const err = data.error || {}
    throw new Error(`WhatsApp API error${err.code ? ` (${err.code})` : ''}: ${err.error_user_msg || err.message || res.statusText}`)
  }
  return data
}

async function send(to, message) {
  const res = await call(`${base()}/${wa.phoneNumberId}/messages`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ messaging_product: 'whatsapp', recipient_type: 'individual', to, ...message }),
  })
  const data = await json(res)
  return data.messages?.[0]?.id
}

export function sendText(to, body, replyTo) {
  const msg = { type: 'text', text: { body, preview_url: true } }
  if (replyTo) msg.context = { message_id: replyTo }
  return send(to, msg)
}

/** type: image | video | audio | document | sticker */
export function sendMedia(to, type, mediaId, caption, fileName, options = {}) {
  const obj = { id: mediaId }
  if (caption && ['image', 'video', 'document'].includes(type)) obj.caption = caption
  if (fileName && type === 'document') obj.filename = fileName
  if (type === 'audio' && options.voice) obj.voice = true
  const msg = { type, [type]: obj }
  if (options.replyTo) msg.context = { message_id: options.replyTo }
  return send(to, msg)
}

export function sendLocation(to, { latitude, longitude, name, address }, replyTo) {
  const location = { latitude: Number(latitude), longitude: Number(longitude) }
  if (name) location.name = String(name)
  if (address) location.address = String(address)
  const msg = { type: 'location', location }
  if (replyTo) msg.context = { message_id: replyTo }
  return send(to, msg)
}

export function sendTemplate(to, name, language, params = []) {
  const template = { name, language: { code: language } }
  if (params.length) {
    template.components = [{ type: 'body', parameters: params.map((v) => ({ type: 'text', text: String(v) })) }]
  }
  return send(to, { type: 'template', template })
}

export async function markAsRead(wamid) {
  const res = await call(`${base()}/${wa.phoneNumberId}/messages`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ messaging_product: 'whatsapp', status: 'read', message_id: wamid }),
  })
  await json(res)
}

/** Upload a local file to WhatsApp, returns media id. */
export async function uploadMedia(filePath, mime, fileName) {
  const baseMime = String(mime || 'application/octet-stream').split(';')[0].trim()
  const form = new FormData()
  form.append('messaging_product', 'whatsapp')
  form.append('type', baseMime)
  form.append('file', new Blob([fs.readFileSync(filePath)], { type: baseMime }), fileName)
  const res = await call(`${base()}/${wa.phoneNumberId}/media`, { method: 'POST', body: form })
  return (await json(res)).id
}

/** Download incoming media. Returns { buffer, mime }. */
export async function downloadMedia(mediaId) {
  const meta = await json(await call(`${base()}/${mediaId}`))
  const res = await call(meta.url)
  if (!res.ok) throw new Error(`Media download failed (${res.status})`)
  return { buffer: Buffer.from(await res.arrayBuffer()), mime: meta.mime_type }
}

export async function fetchTemplates() {
  if (!wa.businessAccountId) throw new Error('Set WHATSAPP_BUSINESS_ACCOUNT_ID in server/settings.env to sync templates.')
  let url = `${base()}/${wa.businessAccountId}/message_templates?limit=100`
  const out = []
  while (url) {
    const data = await json(await call(url))
    out.push(...(data.data || []))
    url = data.paging?.next || null
  }
  return out
}

// ---- WhatsApp Business Calling API

export function sendCallPermissionRequest(to, bodyText) {
  return send(to, {
    type: 'interactive',
    interactive: {
      type: 'call_permission_request',
      action: { name: 'call_permission_request' },
      body: { text: bodyText || 'We would like to call you on WhatsApp. Please tap Allow to receive our call.' },
    },
  })
}

/** action: pre_accept | accept | reject | terminate */
export async function callAction(callId, action, sdpAnswer) {
  const payload = { messaging_product: 'whatsapp', call_id: callId, action }
  if (sdpAnswer) payload.session = { sdp_type: 'answer', sdp: sdpAnswer }
  const res = await call(`${base()}/${wa.phoneNumberId}/calls`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  })
  return json(res)
}

/** Initiate an outbound business-initiated WhatsApp voice call with a WebRTC SDP offer. Returns callId (wacid). */
export async function initiateCall(to, sdpOffer) {
  const res = await call(`${base()}/${wa.phoneNumberId}/calls`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      messaging_product: 'whatsapp',
      to,
      action: 'connect',
      session: { sdp_type: 'offer', sdp: sdpOffer },
    }),
  })
  const data = await json(res)
  const callId = data.calls?.[0]?.id
  if (!callId) throw new Error('WhatsApp did not return a call ID.')
  return callId
}

export async function getCallingSettings() {
  const res = await call(`${base()}/${wa.phoneNumberId}/settings`)
  return json(res)
}

export async function updateCallingSettings(calling) {
  const res = await call(`${base()}/${wa.phoneNumberId}/settings`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ calling }),
  })
  return json(res)
}
