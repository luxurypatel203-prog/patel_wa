// WhatsApp Business Calling API (WebRTC signaling + call history logs)
import { nowIso, one, run, tx } from './db.js'
import * as wa from './whatsapp.js'
import * as push from './push.js'
import { contactResource, isWindowOpen } from './resources.js'
import { emitConversation, emitMessage, getIo, UserError } from './inbox.js'

// Active calls in memory: callId (wacid) -> call state
const activeCalls = new Map()

function emit(event, payload) {
  const io = getIo()
  if (io) io.to('inbox').emit(event, payload)
}

function formatDuration(sec) {
  const s = Math.max(0, Math.round(Number(sec) || 0))
  const m = Math.floor(s / 60)
  const r = s % 60
  return m > 0 ? `${m}m ${String(r).padStart(2, '0')}s` : `${r}s`
}

async function ensureConversation(waId, profileName) {
  return tx(async () => {
    await run('INSERT OR IGNORE INTO contacts (wa_id, source) VALUES (?, ?)', waId, 'WhatsApp')
    const contact = await one('SELECT * FROM contacts WHERE wa_id = ?', waId)
    if (profileName && contact.profile_name !== profileName) {
      await run('UPDATE contacts SET profile_name = ? WHERE id = ?', profileName, contact.id)
    }
    await run('INSERT OR IGNORE INTO conversations (contact_id) VALUES (?)', contact.id)
    const conv = await one('SELECT * FROM conversations WHERE contact_id = ?', contact.id)
    return { contact: await one('SELECT * FROM contacts WHERE id = ?', contact.id), conv }
  })
}

async function createCallLog({ convId, direction, callId, body, status, userId = null, payload = null, incoming = false }) {
  const existing = await one('SELECT id FROM messages WHERE wa_message_id = ?', callId)
  if (existing) return existing.id
  const now = nowIso()
  const r = await run(
    `INSERT INTO messages (conversation_id, direction, wa_message_id, type, body, status, user_id, payload, created_at)
     VALUES (?, ?, ?, 'call', ?, ?, ?, ?, ?)`,
    convId, direction, callId, body, status, userId, payload ? JSON.stringify(payload) : null, now)
  const id = Number(r.lastInsertRowid)
  if (incoming) {
    await run(`UPDATE conversations SET last_incoming_at = ?, last_message_at = ?, last_message_preview = ?,
         unread_count = unread_count + 1, status = 'open' WHERE id = ?`, now, now, body, convId)
  } else {
    await run('UPDATE conversations SET last_message_at = ?, last_message_preview = ? WHERE id = ?', now, body, convId)
  }
  await emitMessage(id)
  return id
}

async function updateCallLog(messageId, convId, body, status) {
  if (!messageId) return
  await run('UPDATE messages SET body = ?, status = ? WHERE id = ?', body, status, messageId)
  await run('UPDATE conversations SET last_message_preview = ? WHERE id = ?', body, convId)
  await emitMessage(messageId)
}

export function listActiveCalls() {
  return [...activeCalls.values()].map((c) => ({
    callId: c.callId,
    conversationId: c.conversationId,
    direction: c.direction,
    status: c.status,
    contact: c.contact,
    sdpOffer: c.direction === 'in' ? c.sdpOffer : null,
    startedAt: c.startedAt,
    connectedAt: c.connectedAt,
  }))
}

// ---------------------------------------------------------------- Meta Webhook (field = calls)

export async function handleCallWebhook(value) {
  const profiles = {}
  for (const c of value.contacts || []) profiles[c.wa_id] = c.profile?.name || null

  for (const c of value.calls || []) {
    const callId = c.id
    const event = c.event
    if (!callId || !event) continue

    console.log(`[call] webhook event=${event} id=${callId} dir=${c.direction || ''} sdp=${c.session?.sdp_type || 'none'}`)

    if (event === 'connect') {
      const sdpType = c.session?.sdp_type
      const sdp = c.session?.sdp || ''

      if (sdpType === 'offer') {
        // Incoming user-initiated call
        const from = c.from
        const { contact, conv } = await ensureConversation(from, profiles[from])
        const contactJson = await contactResource(contact)
        const messageId = await createCallLog({
          convId: conv.id,
          direction: 'in',
          callId,
          body: 'Incoming voice call (ringing...)',
          status: 'received',
          payload: { call_id: callId, event: 'connect', direction: 'in' },
          incoming: true,
        })
        const state = {
          callId,
          conversationId: conv.id,
          contactId: contact.id,
          waId: from,
          contact: contactJson,
          direction: 'in',
          status: 'ringing',
          sdpOffer: sdp,
          sdpAnswer: null,
          startedAt: nowIso(),
          connectedAt: null,
          userId: null,
          messageId,
        }
        activeCalls.set(callId, state)
        emit('call.incoming', {
          callId,
          conversationId: conv.id,
          direction: 'in',
          status: 'ringing',
          contact: contactJson,
          sdpOffer: sdp,
          startedAt: state.startedAt,
        })
        push.notifyIncomingCall(state).catch((e) => console.error('[push]', e.message))
      } else if (sdpType === 'answer') {
        // Customer answered our outbound call
        const state = activeCalls.get(callId)
        if (state) {
          state.status = 'connected'
          state.connectedAt = nowIso()
          state.sdpAnswer = sdp
          await updateCallLog(state.messageId, state.conversationId, 'Outgoing voice call (connected)', 'delivered')
        }
        emit('call.answered', { callId, sdpAnswer: sdp })
      }
    } else if (event === 'terminate') {
      const state = activeCalls.get(callId)
      const duration = c.duration ?? (state?.connectedAt ? Math.round((Date.now() - new Date(state.connectedAt).getTime()) / 1000) : 0)
      const rawStatus = String(c.status || '').toUpperCase()
      if (state) {
        let label
        if (state.connectedAt || duration > 0) {
          label = `${state.direction === 'in' ? 'Incoming' : 'Outgoing'} voice call · ${formatDuration(duration)}`
        } else if (rawStatus === 'REJECTED') {
          label = `${state.direction === 'in' ? 'Declined' : 'Rejected'} voice call`
        } else {
          label = state.direction === 'in' ? 'Missed voice call' : 'Unanswered voice call'
        }
        await updateCallLog(state.messageId, state.conversationId, label, state.direction === 'in' ? 'received' : 'delivered')
        activeCalls.delete(callId)
      }
      emit('call.terminated', { callId, reason: rawStatus || 'ended', duration })
      push.notifyCallEnded(callId, rawStatus || 'ENDED').catch((e) => console.error('[push]', e.message))
    }
  }

  for (const s of value.statuses || []) {
    if (!s.id || !s.status) continue
    console.log(`[call] status id=${s.id} status=${s.status}`)
    const state = activeCalls.get(s.id)
    if (state) {
      const st = String(s.status).toUpperCase()
      if (st === 'RINGING') state.status = 'ringing'
      else if (st === 'ACCEPTED') {
        state.status = 'connected'
        if (!state.connectedAt) state.connectedAt = nowIso()
      } else if (st === 'REJECTED' || st === 'TERMINATED') {
        const duration = state.connectedAt ? Math.round((Date.now() - new Date(state.connectedAt).getTime()) / 1000) : 0
        const label = duration > 0
          ? `${state.direction === 'in' ? 'Incoming' : 'Outgoing'} voice call · ${formatDuration(duration)}`
          : st === 'REJECTED'
            ? `${state.direction === 'in' ? 'Declined' : 'Rejected'} voice call`
            : `${state.direction === 'in' ? 'Missed' : 'Unanswered'} voice call`
        await updateCallLog(state.messageId, state.conversationId, label, state.direction === 'in' ? 'received' : 'delivered')
        activeCalls.delete(s.id)
        push.notifyCallEnded(s.id, st).catch((e) => console.error('[push]', e.message))
      }
    }
    emit('call.status', { callId: s.id, status: s.status })
  }
}

// ---------------------------------------------------------------- Agent Actions (REST API)

export async function acceptIncomingCall(callId, sdpAnswer, userId) {
  const state = activeCalls.get(callId)
  if (!state) throw new UserError('This call is no longer active or already ended.', 404)
  if (!sdpAnswer) throw new UserError('Missing WebRTC SDP answer.')

  // Meta recommends pre_accept followed by accept with the same SDP answer
  await wa.callAction(callId, 'pre_accept', sdpAnswer)
  await wa.callAction(callId, 'accept', sdpAnswer)

  state.status = 'connected'
  state.connectedAt = nowIso()
  state.sdpAnswer = sdpAnswer
  state.userId = userId

  await updateCallLog(state.messageId, state.conversationId, 'Incoming voice call (connected)', 'received')
  emit('call.accepted', { callId, userId })
  push.notifyCallEnded(callId, 'ACCEPTED').catch((e) => console.error('[push]', e.message))
  return { ok: true, callId }
}

export async function rejectIncomingCall(callId, userId) {
  const state = activeCalls.get(callId)
  try {
    await wa.callAction(callId, 'reject')
  } catch (e) {
    console.warn('[call] reject warning:', e.message)
  }
  if (state) {
    await updateCallLog(state.messageId, state.conversationId, 'Declined voice call', 'received')
    activeCalls.delete(callId)
  }
  emit('call.terminated', { callId, reason: 'REJECTED', duration: 0, userId })
  push.notifyCallEnded(callId, 'REJECTED').catch((e) => console.error('[push]', e.message))
  return { ok: true, callId }
}

export async function terminateCall(callId, userId) {
  const state = activeCalls.get(callId)
  try {
    await wa.callAction(callId, 'terminate')
  } catch (e) {
    console.warn('[call] terminate warning:', e.message)
  }
  if (state) {
    const duration = state.connectedAt ? Math.round((Date.now() - new Date(state.connectedAt).getTime()) / 1000) : 0
    const label = duration > 0
      ? `${state.direction === 'in' ? 'Incoming' : 'Outgoing'} voice call · ${formatDuration(duration)}`
      : `${state.direction === 'in' ? 'Missed' : 'Cancelled'} voice call`
    await updateCallLog(state.messageId, state.conversationId, label, state.direction === 'in' ? 'received' : 'sent')
    activeCalls.delete(callId)
  }
  emit('call.terminated', { callId, reason: 'TERMINATED', duration: 0, userId })
  push.notifyCallEnded(callId, 'TERMINATED').catch((e) => console.error('[push]', e.message))
  return { ok: true, callId }
}

export async function startOutgoingCall(conv, userId, sdpOffer) {
  if (!sdpOffer) throw new UserError('Missing WebRTC SDP offer.')
  const contact = await one('SELECT * FROM contacts WHERE id = ?', conv.contact_id)
  if (!contact) throw new UserError('Contact not found.', 404)

  let callId
  try {
    callId = await wa.initiateCall(contact.wa_id, sdpOffer)
  } catch (e) {
    const msg = String(e.message || '')
    const needsPerm = /\(138006\)|permission/i.test(msg)
    if (needsPerm) {
      if (isWindowOpen(conv)) {
        const recentPerm = await one(
          `SELECT id FROM messages
           WHERE conversation_id = ? AND direction = 'out' AND type = 'call_permission'
             AND created_at > ?
           ORDER BY id DESC LIMIT 1`,
          conv.id,
          new Date(Date.now() - 86400000).toISOString(),
        )
        if (!recentPerm) {
          try {
            await requestCallPermission(conv, userId)
            throw new UserError(
              'Meta requires customer call permission once before outgoing calls. Permission request has been sent automatically — once the customer taps Allow, Call will connect directly.',
              422,
            )
          } catch (permErr) {
            if (permErr instanceof UserError) throw permErr
          }
        } else {
          throw new UserError(
            'Call permission request was already sent to this customer. Once they tap Allow on WhatsApp (or call you once), Call will connect directly.',
            422,
          )
        }
      }
      throw new UserError(
        'Meta requires customer call permission before outgoing calls. Send a template or wait for the customer to message/call first.',
        422,
      )
    }
    throw e
  }
  const contactJson = await contactResource(contact)
  const messageId = await createCallLog({
    convId: conv.id,
    direction: 'out',
    callId,
    body: 'Outgoing voice call (calling...)',
    status: 'sent',
    userId,
    payload: { call_id: callId, event: 'connect', direction: 'out' },
    incoming: false,
  })

  const state = {
    callId,
    conversationId: conv.id,
    contactId: contact.id,
    waId: contact.wa_id,
    contact: contactJson,
    direction: 'out',
    status: 'ringing',
    sdpOffer,
    sdpAnswer: null,
    startedAt: nowIso(),
    connectedAt: null,
    userId,
    messageId,
  }
  activeCalls.set(callId, state)
  await emitConversation(conv.id)
  return { callId, conversationId: conv.id, contact: contactJson, startedAt: state.startedAt }
}

export async function requestCallPermission(conv, userId, bodyText) {
  if (!isWindowOpen(conv)) {
    throw new UserError('The 24-hour reply window is closed. Send a template first, or wait for the customer to message you.')
  }
  const contact = await one('SELECT * FROM contacts WHERE id = ?', conv.contact_id)
  if (!contact) throw new UserError('Contact not found.', 404)
  const text = bodyText || 'We would like to call you on WhatsApp. Please tap Allow to receive our call.'

  const r = await run(
    `INSERT INTO messages (conversation_id, direction, type, body, status, user_id)
     VALUES (?, 'out', 'call_permission', ?, 'pending', ?)`,
    conv.id, text, userId)
  const id = Number(r.lastInsertRowid)
  await run('UPDATE conversations SET last_message_at = ?, last_message_preview = ? WHERE id = ?', nowIso(), 'Call permission request', conv.id)

  try {
    const wamid = await wa.sendCallPermissionRequest(contact.wa_id, text)
    await run('UPDATE messages SET wa_message_id = ?, status = ?, error = NULL WHERE id = ?', wamid, 'sent', id)
  } catch (e) {
    console.error('[call-permission]', e.message)
    await run('UPDATE messages SET status = ?, error = ? WHERE id = ?', 'failed', e.message, id)
  }
  await emitMessage(id)
  return one('SELECT * FROM messages WHERE id = ?', id)
}
