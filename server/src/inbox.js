// Inbox logic shared by the webhook and the REST API.
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { execFile } from 'node:child_process'
import { promisify } from 'node:util'
import ffmpegPath from 'ffmpeg-static'
import { config } from './config.js'
import { nowIso, one, run, tx } from './db.js'
import * as wa from './whatsapp.js'
import * as push from './push.js'
import { conversationResource, isWindowOpen, messageResource, previewText } from './resources.js'

const execFileAsync = promisify(execFile)

// ---------------------------------------------------------------- realtime
let io = null
export const setIo = (server) => (io = server)
export const getIo = () => io

/** Immediately disconnect active realtime sockets for a user (or all users if userId is null). */
export function disconnectUserSockets(userId = null) {
  if (!io) return 0
  let count = 0
  for (const socket of io.sockets.sockets.values()) {
    if (userId == null || socket.data.user?.id === userId) {
      socket.emit('auth.logout')
      socket.disconnect(true)
      count++
    }
  }
  return count
}

/** Returns Map<userId, activeSocketCount> for currently connected realtime clients. */
export function getOnlineCountsByUser() {
  const counts = new Map()
  if (!io) return counts
  for (const socket of io.sockets.sockets.values()) {
    const uid = socket.data.user?.id
    if (uid != null) counts.set(uid, (counts.get(uid) || 0) + 1)
  }
  return counts
}

export async function emitMessage(messageId) {
  const m = await one('SELECT * FROM messages WHERE id = ?', messageId)
  if (!m || !io) return
  const conv = await one('SELECT * FROM conversations WHERE id = ?', m.conversation_id)
  if (!conv) return
  const [message, conversation] = await Promise.all([messageResource(m), conversationResource(conv)])
  io.to('inbox').emit('message.saved', { message, conversation })
}

export async function emitConversation(conversationId) {
  const conv = await one('SELECT * FROM conversations WHERE id = ?', conversationId)
  if (conv && io) io.to('inbox').emit('conversation.updated', { conversation: await conversationResource(conv) })
}

export async function deleteMessage(conv, messageId) {
  const m = await one('SELECT * FROM messages WHERE id = ? AND conversation_id = ?', Number(messageId), conv.id)
  if (!m) throw new UserError('Message not found.', 404)

  if (m.media_path) {
    const rel = m.media_path.replace(/\\/g, '/')
    const file = path.resolve(config.storageDir, rel)
    if (file.startsWith(config.storageDir + path.sep) && fs.existsSync(file)) {
      fs.unlink(file, () => {})
    }
  }

  await run('DELETE FROM messages WHERE id = ? AND conversation_id = ?', m.id, conv.id)

  const latest = await one(
    `SELECT * FROM messages WHERE conversation_id = ? AND direction != 'note' ORDER BY id DESC LIMIT 1`,
    conv.id,
  )
  if (latest) {
    await run(
      'UPDATE conversations SET last_message_preview = ?, last_message_at = ? WHERE id = ?',
      preview(latest),
      latest.created_at || conv.last_message_at,
      conv.id,
    )
  } else {
    await run('UPDATE conversations SET last_message_preview = ? WHERE id = ?', '', conv.id)
  }

  const updatedConv = await one('SELECT * FROM conversations WHERE id = ?', conv.id)
  const convJson = updatedConv ? await conversationResource(updatedConv) : null
  if (io) {
    io.to('inbox').emit('message.deleted', { id: m.id, conversation_id: conv.id, conversation: convJson })
  }
  return { ok: true, id: m.id, conversation: convJson }
}

export class UserError extends Error {
  constructor(message, status = 422) {
    super(message)
    this.status = status
  }
}

const preview = (m) => previewText(m).slice(0, 120)

// ---------------------------------------------------------------- incoming

/** Handle one `value` object from a webhook change (field = messages). */
export async function handleWebhookValue(value) {
  const profiles = {}
  for (const c of value.contacts || []) profiles[c.wa_id] = c.profile?.name || null

  for (const m of value.messages || []) {
    const id = await storeIncoming(m, profiles[m.from])
    if (id) {
      await emitMessage(id)
      push.notifyNewMessage(id).catch((e) => console.error('[push]', e.message))
    }
  }
  for (const s of value.statuses || []) await applyStatus(s)
}

async function storeIncoming(m, profileName) {
  if (await one('SELECT id FROM messages WHERE wa_message_id = ?', m.id)) return null // Meta may resend

  let type = m.type || 'unsupported'
  let body = null, mediaId = null, mime = null, fileName = null
  if (type === 'text') body = m.text?.body || ''
  else if (['image', 'video', 'audio', 'document', 'sticker'].includes(type)) {
    const o = m[type] || {}
    body = o.caption || null; mediaId = o.id || null; mime = o.mime_type || null; fileName = o.filename || null
  } else if (type === 'location') body = [m.location?.name, m.location?.address].filter(Boolean).join(' ') || null
  else if (type === 'button') { body = m.button?.text || ''; type = 'text' }
  else if (type === 'interactive') {
    const cpr = m.interactive?.call_permission_reply
    if (cpr) {
      const resp = cpr.response || 'updated'
      const prefix = cpr.response_source === 'automatic' ? 'Auto callback permission' : 'Call permission'
      const suffix = cpr.is_permanent ? ' (permanent)' : cpr.response_source === 'automatic' ? ' (7 days)' : ''
      body = `${prefix}: ${resp}${suffix}`
      type = 'call_permission'
    } else {
      body = m.interactive?.button_reply?.title || m.interactive?.list_reply?.title || ''
      type = 'text'
    }
  }
  else if (type === 'reaction') body = m.reaction?.emoji || ''
  else body = 'Unsupported message type: ' + type

  const sentAt = m.timestamp ? new Date(Number(m.timestamp) * 1000).toISOString() : nowIso()

  const messageId = await tx(async () => {
    await run('INSERT OR IGNORE INTO contacts (wa_id, source) VALUES (?, ?)', m.from, 'WhatsApp')
    const contact = await one('SELECT * FROM contacts WHERE wa_id = ?', m.from)
    if (profileName && contact.profile_name !== profileName) await run('UPDATE contacts SET profile_name = ? WHERE id = ?', profileName, contact.id)

    await run('INSERT OR IGNORE INTO conversations (contact_id) VALUES (?)', contact.id)
    const conv = await one('SELECT * FROM conversations WHERE contact_id = ?', contact.id)

    const r = await run(
      `INSERT INTO messages (conversation_id, direction, wa_message_id, type, body, media_id, media_mime, file_name, status, reply_to_wa_id, payload, created_at)
       VALUES (?, 'in', ?, ?, ?, ?, ?, ?, 'received', ?, ?, ?)`,
      conv.id, m.id, type, body, mediaId, mime, fileName, m.context?.id || null, JSON.stringify(m), sentAt)

    await run(`UPDATE conversations SET last_incoming_at = ?, last_message_at = ?, last_message_preview = ?,
         unread_count = unread_count + 1, status = 'open' WHERE id = ?`,
      sentAt, sentAt, preview({ type, body, file_name: fileName }), conv.id)

    return Number(r.lastInsertRowid)
  })

  if (mediaId) downloadIncomingMedia(messageId).catch((e) => console.error('[media]', e.message))
  return messageId
}

const RANK = { pending: 0, sent: 1, delivered: 2, read: 3 }

async function applyStatus(s) {
  const m = await one('SELECT * FROM messages WHERE wa_message_id = ?', s.id || '')
  if (!m) return
  if (s.status === 'failed') {
    const err = s.errors?.[0] || {}
    const errText = [err.title || 'Failed', err.error_data?.details || err.message].filter(Boolean).join('. ')
    if (m.direction === 'out' && m.type === 'audio' && (err.code === 131053 || /mediaEngineStatus/i.test(errText))) {
      const retried = await retryAudioAsMp3(m).catch((e) => {
        console.error('[audio-fallback]', e.message)
        return false
      })
      if (retried) return
    }
    await run('UPDATE messages SET status = ?, error = ? WHERE id = ?', 'failed', errText, m.id)
  } else if (s.status in RANK && RANK[s.status] > (RANK[m.status] ?? -1)) {
    await run('UPDATE messages SET status = ? WHERE id = ?', s.status, m.id)
  } else return
  await emitMessage(m.id)
}

const EXT = {
  'image/jpeg': 'jpg', 'image/png': 'png', 'image/webp': 'webp', 'video/mp4': 'mp4', 'video/3gpp': '3gp',
  'audio/ogg': 'ogg', 'audio/mpeg': 'mp3', 'audio/mp4': 'm4a', 'audio/aac': 'aac', 'audio/amr': 'amr', 'application/pdf': 'pdf',
}

export function newStoragePath(fileName, mime) {
  const ext = fileName && fileName.includes('.') ? fileName.split('.').pop().toLowerCase().replace(/[^a-z0-9]/g, '') : EXT[(mime || '').split(';')[0]]
  const d = new Date()
  const rel = ['whatsapp', String(d.getFullYear()), String(d.getMonth() + 1).padStart(2, '0'), crypto.randomUUID() + (ext ? '.' + ext : '')].join('/')
  fs.mkdirSync(path.join(config.storageDir, path.dirname(rel)), { recursive: true })
  return rel
}

// WhatsApp media links expire, so every incoming file is copied to our own storage.
async function downloadIncomingMedia(messageId, attempt = 1) {
  const m = await one('SELECT * FROM messages WHERE id = ?', messageId)
  if (!m?.media_id || m.media_path) return
  try {
    const { buffer, mime } = await wa.downloadMedia(m.media_id)
    const rel = newStoragePath(m.file_name, mime)
    fs.writeFileSync(path.join(config.storageDir, rel), buffer)
    await run('UPDATE messages SET media_path = ?, media_mime = COALESCE(?, media_mime), file_size = ? WHERE id = ?', rel, mime, buffer.length, messageId)
    await emitMessage(messageId)
  } catch (e) {
    if (attempt < 3) return setTimeout(() => downloadIncomingMedia(messageId, attempt + 1), 30000 * attempt)
    throw e
  }
}

// ---------------------------------------------------------------- outgoing

function ensureWindowOpen(conv) {
  if (!isWindowOpen(conv)) {
    throw new UserError('The 24-hour reply window is closed for this chat. Send an approved template instead.')
  }
}

async function createOutgoing(conv, userId, data) {
  const r = await run(
    `INSERT INTO messages (conversation_id, direction, type, body, media_path, media_mime, file_name, file_size, reply_to_wa_id, payload, status, user_id)
     VALUES (?, 'out', ?, ?, ?, ?, ?, ?, ?, ?, 'pending', ?)`,
    conv.id, data.type, data.body ?? null, data.media_path ?? null, data.media_mime ?? null, data.file_name ?? null,
    data.file_size ?? null, data.reply_to_wa_id ?? null, data.payload ? JSON.stringify(data.payload) : null, userId)
  const id = Number(r.lastInsertRowid)
  await run('UPDATE conversations SET last_message_at = ?, last_message_preview = ? WHERE id = ?', nowIso(), preview(data), conv.id)
  return id
}

async function deliver(messageId, sendFn) {
  try {
    const wamid = await sendFn()
    await run('UPDATE messages SET wa_message_id = ?, status = ?, error = NULL WHERE id = ?', wamid, 'sent', messageId)
  } catch (e) {
    console.error('[send]', e.message)
    await run('UPDATE messages SET status = ?, error = ? WHERE id = ?', 'failed', e.message, messageId)
  }
  await emitMessage(messageId)
  return one('SELECT * FROM messages WHERE id = ?', messageId)
}

const waIdOf = async (conv) => (await one('SELECT wa_id FROM contacts WHERE id = ?', conv.contact_id)).wa_id

export async function sendText(conv, userId, text, replyTo) {
  ensureWindowOpen(conv)
  const id = await createOutgoing(conv, userId, { type: 'text', body: text, reply_to_wa_id: replyTo })
  return deliver(id, async () => wa.sendText(await waIdOf(conv), text, replyTo))
}

const META_AUDIO_MIMES = new Set(['audio/ogg', 'audio/mp4', 'audio/mpeg', 'audio/aac', 'audio/amr'])

async function convertToVoiceOgg(srcPath, destPath) {
  if (!ffmpegPath) throw new Error('ffmpeg binary not available')
  await execFileAsync(
    ffmpegPath,
    [
      '-y',
      '-i', srcPath,
      '-vn',
      '-map_metadata', '-1',
      '-map_chapters', '-1',
      '-fflags', '+bitexact',
      '-af', 'aresample=48000:async=1:first_pts=0,asetpts=N/SR/TB',
      '-c:a', 'libopus',
      '-b:a', '32k',
      '-ac', '1',
      '-ar', '48000',
      '-vbr', 'on',
      '-application', 'voip',
      '-avoid_negative_ts', 'make_zero',
      '-f', 'ogg',
      destPath,
    ],
    { timeout: 60000 },
  )
}

async function convertToMp3(srcPath, destPath) {
  if (!ffmpegPath) throw new Error('ffmpeg binary not available')
  await execFileAsync(
    ffmpegPath,
    [
      '-y',
      '-i', srcPath,
      '-vn',
      '-map_metadata', '-1',
      '-map_chapters', '-1',
      '-c:a', 'libmp3lame',
      '-b:a', '64k',
      '-ac', '1',
      '-ar', '44100',
      '-f', 'mp3',
      destPath,
    ],
    { timeout: 60000 },
  )
}

async function retryAudioAsMp3(m) {
  let payload = {}
  try { payload = m.payload ? JSON.parse(m.payload) : {} } catch { payload = {} }
  if (payload.fallback_mp3) return false

  const srcRel = m.media_path ? m.media_path.replace(/\\/g, '/') : null
  const srcFile = srcRel ? path.resolve(config.storageDir, srcRel) : null
  if (!srcFile || !fs.existsSync(srcFile)) return false

  const conv = await one('SELECT * FROM conversations WHERE id = ?', m.conversation_id)
  if (!conv) return false

  payload.fallback_mp3 = true
  await run('UPDATE messages SET payload = ? WHERE id = ?', JSON.stringify(payload), m.id)

  const mp3Rel = newStoragePath('voice-note.mp3', 'audio/mpeg')
  const mp3Dest = path.join(config.storageDir, mp3Rel)
  await convertToMp3(srcFile, mp3Dest)
  const size = fs.statSync(mp3Dest).size
  const mediaId = await wa.uploadMedia(mp3Dest, 'audio/mpeg', 'voice-note.mp3')
  const wamid = await wa.sendMedia(await waIdOf(conv), 'audio', mediaId, null, 'voice-note.mp3', {
    replyTo: m.reply_to_wa_id || null,
    voice: false,
  })
  await run(
    `UPDATE messages
     SET wa_message_id = ?, media_id = ?, media_path = ?, media_mime = 'audio/mpeg',
         file_name = 'voice-note.mp3', file_size = ?, status = 'sent', error = NULL
     WHERE id = ?`,
    wamid, mediaId, mp3Rel, size, m.id,
  )
  await emitMessage(m.id)
  return true
}

function moveTempFile(src, dest) {
  try {
    fs.renameSync(src, dest)
  } catch (e) {
    if (e.code !== 'EXDEV') throw e
    fs.copyFileSync(src, dest)
    fs.unlinkSync(src)
  }
}

/** file = multer file object (already saved to a temp path) */
export async function sendFile(conv, userId, file, caption, options = {}) {
  ensureWindowOpen(conv)
  const replyTo = options.replyTo || null
  const wantVoice = !!options.voice
  let mime = String(file.mimetype || 'application/octet-stream').split(';')[0].trim().toLowerCase()
  let fileName = file.originalname || 'file'
  let fileSize = file.size
  let isVoice = false

  const needsAudioTranscode = wantVoice || (mime.startsWith('audio/') && !META_AUDIO_MIMES.has(mime))
  let type
  let rel
  let dest

  if (needsAudioTranscode) {
    type = 'audio'
    rel = newStoragePath('voice-note.ogg', 'audio/ogg')
    dest = path.join(config.storageDir, rel)
    try {
      await convertToVoiceOgg(file.path, dest)
      mime = 'audio/ogg'
      fileName = wantVoice ? 'voice-note.ogg' : (fileName.replace(/\.[^.]+$/, '') + '.ogg')
      fileSize = fs.statSync(dest).size
      isVoice = wantVoice
      if (fs.existsSync(file.path)) fs.unlinkSync(file.path)
    } catch (e) {
      console.error('[audio-convert]', e.message)
      if (fs.existsSync(dest)) fs.unlinkSync(dest)
      if (META_AUDIO_MIMES.has(mime)) {
        rel = newStoragePath(fileName, mime)
        dest = path.join(config.storageDir, rel)
        moveTempFile(file.path, dest)
        isVoice = wantVoice && mime === 'audio/ogg'
      } else {
        throw new UserError('Could not process voice recording. Please try recording again.')
      }
    }
  } else {
    type = ['image/jpeg', 'image/png'].includes(mime) ? 'image'
      : mime.startsWith('video/') ? 'video'
      : mime.startsWith('audio/') ? 'audio' : 'document'
    rel = newStoragePath(fileName, mime)
    dest = path.join(config.storageDir, rel)
    moveTempFile(file.path, dest)
  }

  const id = await createOutgoing(conv, userId, {
    type,
    body: caption || null,
    media_path: rel,
    media_mime: mime,
    file_name: fileName,
    file_size: fileSize,
    reply_to_wa_id: replyTo,
    payload: isVoice ? { voice: true } : null,
  })
  return deliver(id, async () => {
    const mediaId = await wa.uploadMedia(dest, mime, fileName)
    await run('UPDATE messages SET media_id = ? WHERE id = ?', mediaId, id)
    return wa.sendMedia(await waIdOf(conv), type, mediaId, caption, fileName, { replyTo, voice: isVoice })
  })
}

export async function sendLocation(conv, userId, loc, replyTo = null) {
  ensureWindowOpen(conv)
  const latitude = Number(loc?.latitude)
  const longitude = Number(loc?.longitude)
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
    throw new UserError('Enter a valid latitude (-90 to 90) and longitude (-180 to 180).')
  }
  const name = typeof loc?.name === 'string' ? loc.name.trim().slice(0, 200) : ''
  const address = typeof loc?.address === 'string' ? loc.address.trim().slice(0, 500) : ''
  const location = { latitude, longitude, ...(name ? { name } : {}), ...(address ? { address } : {}) }
  const body = [name, address].filter(Boolean).join(' — ') || `${latitude.toFixed(5)}, ${longitude.toFixed(5)}`
  const id = await createOutgoing(conv, userId, {
    type: 'location',
    body,
    reply_to_wa_id: replyTo || null,
    payload: { location },
  })
  return deliver(id, async () => wa.sendLocation(await waIdOf(conv), location, replyTo || null))
}

export function templateBody(t) {
  const comps = JSON.parse(t.components || '[]')
  return comps.find((c) => c.type === 'BODY')?.text || ''
}
export function templateParamCount(t) {
  return new Set([...templateBody(t).matchAll(/\{\{\s*(\d+)\s*\}\}/g)].map((x) => x[1])).size
}

/** Templates are allowed even when the 24h window is closed. */
export async function sendTemplate(conv, userId, t, params = []) {
  let text = templateBody(t)
  params.forEach((v, i) => { text = text.replace(new RegExp(`\\{\\{\\s*${i + 1}\\s*\\}\\}`, 'g'), String(v)) })
  const id = await createOutgoing(conv, userId, { type: 'template', body: text || t.name, payload: { template: t.name, language: t.language, params } })
  return deliver(id, async () => wa.sendTemplate(await waIdOf(conv), t.name, t.language, params))
}

/** Internal note: staff only, never sent to WhatsApp. */
export async function addNote(conv, userId, text) {
  const r = await run(`INSERT INTO messages (conversation_id, direction, type, body, status, user_id) VALUES (?, 'note', 'text', ?, 'sent', ?)`, conv.id, text, userId)
  const id = Number(r.lastInsertRowid)
  await emitMessage(id)
  return one('SELECT * FROM messages WHERE id = ?', id)
}

export async function markConversationRead(conv) {
  if (!conv.unread_count) return
  await run('UPDATE conversations SET unread_count = 0 WHERE id = ?', conv.id)
  await emitConversation(conv.id)
  const last = await one(
    `SELECT wa_message_id FROM messages
     WHERE conversation_id = ? AND direction = 'in' AND type NOT IN ('call', 'call_permission') AND wa_message_id LIKE 'wamid.%'
     ORDER BY id DESC LIMIT 1`,
    conv.id,
  )
  if (last?.wa_message_id) wa.markAsRead(last.wa_message_id).catch((e) => console.error('[read]', e.message))
}

export function normalisePhone(phone) {
  let digits = String(phone).replace(/\D+/g, '')
  if (digits.length === 10) digits = config.defaultCountryCode + digits
  return digits.replace(/^0+/, '')
}
