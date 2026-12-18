// Turns database rows into the JSON the web portal / mobile app expects.
import crypto from 'node:crypto'
import { config } from './config.js'
import { all, one } from './db.js'

const WINDOW_MS = 24 * 60 * 60 * 1000

export const displayName = (c) => c.name || c.profile_name || '+' + c.wa_id

export function windowExpiresAt(conv) {
  return conv.last_incoming_at ? new Date(new Date(conv.last_incoming_at).getTime() + WINDOW_MS) : null
}
export const isWindowOpen = (conv) => {
  const exp = windowExpiresAt(conv)
  return !!exp && exp.getTime() > Date.now()
}

// ---- signed media links (so <img>/<audio> work without a login header)
export function signMedia(messageId, days = 7) {
  const expires = Math.floor(Date.now() / 1000) + days * 86400
  const sig = crypto.createHmac('sha256', config.jwtSecret).update(`${messageId}.${expires}`).digest('hex')
  return `${config.appUrl}/api/media/${messageId}?expires=${expires}&signature=${sig}`
}
export function verifyMediaSignature(messageId, expires, signature) {
  if (!expires || !signature || Number(expires) < Date.now() / 1000) return false
  const expected = crypto.createHmac('sha256', config.jwtSecret).update(`${messageId}.${expires}`).digest('hex')
  return expected.length === String(signature).length && crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(String(signature)))
}

export async function contactResource(c, withNotes = false) {
  const out = {
    id: c.id,
    wa_id: c.wa_id,
    phone: '+' + c.wa_id,
    name: c.name,
    profile_name: c.profile_name,
    display_name: displayName(c),
    labels: JSON.parse(c.labels || '[]'),
    source: c.source,
    blocked: !!c.blocked,
    created_at: c.created_at,
  }
  if (withNotes) {
    out.notes = await all(
      `SELECT n.id, n.body, n.created_at, u.name AS user FROM contact_notes n LEFT JOIN users u ON u.id = n.user_id
       WHERE n.contact_id = ? ORDER BY n.id DESC`, c.id)
  }
  return out
}

export async function conversationResource(conv, withNotes = false, prefetched = null) {
  const contact = prefetched?.contact ?? await one('SELECT * FROM contacts WHERE id = ?', conv.contact_id)
  const assignee = prefetched && 'assignee' in prefetched
    ? prefetched.assignee
    : (conv.assigned_user_id ? await one('SELECT id, name FROM users WHERE id = ?', conv.assigned_user_id) : null)
  const exp = windowExpiresAt(conv)
  return {
    id: conv.id,
    status: conv.status,
    unread_count: conv.unread_count,
    last_message_preview: conv.last_message_preview,
    last_message_at: conv.last_message_at,
    window_expires_at: exp ? exp.toISOString() : null,
    window_open: isWindowOpen(conv),
    assignee: assignee ? { id: assignee.id, name: assignee.name } : null,
    contact: await contactResource(contact, withNotes),
  }
}

function formatQuotedMessage(q) {
  if (!q) return null
  return {
    id: q.id,
    wa_message_id: q.wa_message_id || null,
    direction: q.direction,
    type: q.type,
    body: q.body,
    file_name: q.file_name || null,
    media_url: (q.media_path || q.media_id) ? signMedia(q.id) : null,
    sender: q.direction === 'out' ? (q.user_name || 'You') : null,
  }
}

export async function messageResource(m, prefetchedUser = undefined, prefetchedReply = undefined) {
  const user = prefetchedUser !== undefined
    ? prefetchedUser
    : (m.user_id ? await one('SELECT id, name FROM users WHERE id = ?', m.user_id) : null)
  let payload = null
  if (m.payload) {
    try { payload = JSON.parse(m.payload) } catch { payload = null }
  }
  let replyTo = null
  if (prefetchedReply !== undefined) {
    replyTo = formatQuotedMessage(prefetchedReply)
  } else if (m.reply_to_wa_id) {
    const q = await one(
      `SELECT m.id, m.wa_message_id, m.direction, m.type, m.body, m.file_name, m.media_path, m.media_id, u.name AS user_name
       FROM messages m LEFT JOIN users u ON u.id = m.user_id
       WHERE m.wa_message_id = ? LIMIT 1`,
      m.reply_to_wa_id,
    )
    replyTo = formatQuotedMessage(q)
  }
  const hasMedia = !!(m.media_path || m.media_id)
  return {
    id: m.id,
    conversation_id: m.conversation_id,
    direction: m.direction,
    type: m.type,
    body: m.body,
    status: m.status,
    error: m.error,
    wa_message_id: m.wa_message_id,
    reply_to_wa_id: m.reply_to_wa_id,
    reply_to: replyTo,
    media_url: hasMedia ? signMedia(m.id) : null,
    media_pending: false,
    media_mime: m.media_mime,
    voice: m.type === 'audio' && !!(payload?.voice || payload?.audio?.voice),
    file_name: m.file_name,
    file_size: m.file_size,
    location: m.type === 'location' ? payload?.location ?? null : null,
    user,
    created_at: m.created_at,
  }
}

export function previewText(m) {
  switch (m.type) {
    case 'text': return m.body || ''
    case 'image': return 'Photo' + (m.body ? ': ' + m.body : '')
    case 'video': return 'Video' + (m.body ? ': ' + m.body : '')
    case 'audio': return 'Voice message'
    case 'document': return m.file_name || 'Document'
    case 'sticker': return 'Sticker'
    case 'location': return 'Location'
    case 'template': return 'Template: ' + (m.body || '')
    case 'reaction': return 'Reaction ' + (m.body || '')
    case 'call': return m.body || 'Voice call'
    case 'call_permission': return 'Call permission request'
    default: return m.type
  }
}
