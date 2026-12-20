// REST API used by the web portal and the mobile app. All routes are under /api.
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import express from 'express'
import multer from 'multer'
import bcrypt from 'bcryptjs'
import { config } from './config.js'
import { all, one, run } from './db.js'
import { issueToken, publicUser, requireAuth } from './auth.js'
import * as inbox from './inbox.js'
import * as calls from './calls.js'
import * as wa from './whatsapp.js'
import { contactResource, conversationResource, messageResource, verifyMediaSignature } from './resources.js'

export const api = express.Router()
const upload = multer({ dest: os.tmpdir(), limits: { fileSize: 100 * 1024 * 1024 } }) // WhatsApp max = 100 MB
const json = express.json({ limit: '1mb' })

// wrap async handlers so errors reach the error middleware
const h = (fn) => (req, res, next) => Promise.resolve().then(() => fn(req, res, next)).catch(next)
const bad = (msg, status = 422) => new inbox.UserError(msg, status)
const str = (v, max = 4096) => (typeof v === 'string' ? v.trim().slice(0, max) : '')

// ---------------------------------------------------------------- simple rate limit for login
const attempts = new Map()
function loginLimit(req, res, next) {
  const key = req.ip
  const now = Date.now()
  const list = (attempts.get(key) || []).filter((t) => now - t < 60000)
  if (list.length >= 10) return res.status(429).json({ message: 'Too many attempts. Try again in a minute.' })
  list.push(now)
  attempts.set(key, list)
  next()
}

// ---------------------------------------------------------------- public
api.post('/login', json, loginLimit, h(async (req, res) => {
  const email = str(req.body?.email, 200).toLowerCase()
  const password = typeof req.body?.password === 'string' ? req.body.password : ''
  let user = await one('SELECT * FROM users WHERE email = ?', email)
  if (!user || !user.is_active || !(await bcrypt.compare(password, user.password_hash))) {
    throw bad('Wrong email or password.')
  }
  // Non-admin users allow only 1 active login device at a time:
  // signing in on a new device automatically logs out the previous device.
  if (user.role !== 'admin') {
    await run('UPDATE users SET token_version = token_version + 1 WHERE id = ?', user.id)
    await run('DELETE FROM device_tokens WHERE user_id = ?', user.id)
    inbox.disconnectUserSockets(user.id)
    user = await one('SELECT * FROM users WHERE id = ?', user.id)
  }
  res.json({ token: issueToken(user), user: publicUser(user) })
}))

api.get('/media/:id', h(async (req, res) => {
  const { expires, signature } = req.query
  if (!verifyMediaSignature(req.params.id, expires, signature)) return res.sendStatus(403)
  const m = await one('SELECT * FROM messages WHERE id = ?', Number(req.params.id))
  if (!m || (!m.media_path && !m.media_id)) return res.sendStatus(404)

  let rel = m.media_path ? m.media_path.replace(/\\/g, '/') : null
  let file = rel ? path.resolve(config.storageDir, rel) : null
  let mediaMime = m.media_mime
  if (file && !file.startsWith(config.storageDir + path.sep)) return res.sendStatus(404)

  if (!file || !fs.existsSync(file)) {
    if (!m.media_id) return res.sendStatus(404)
    try {
      const { buffer, mime } = await wa.downloadMedia(m.media_id)
      if (mime && !mediaMime) mediaMime = mime
      if (!rel) {
        rel = inbox.newStoragePath(m.file_name, mediaMime)
        file = path.resolve(config.storageDir, rel)
      } else {
        fs.mkdirSync(path.dirname(file), { recursive: true })
      }
      fs.writeFileSync(file, buffer)
      if (!m.media_path || m.media_path.includes('\\')) {
        await run(
          'UPDATE messages SET media_path = ?, media_mime = COALESCE(?, media_mime), file_size = COALESCE(file_size, ?) WHERE id = ?',
          rel, mime || null, buffer.length, m.id,
        )
      }
    } catch {
      return res.sendStatus(404)
    }
  }
  res.setHeader('Content-Type', mediaMime || 'application/octet-stream')
  res.setHeader('Cache-Control', 'private, max-age=86400')
  res.setHeader('X-Content-Type-Options', 'nosniff')
  if (m.type === 'document' || !/^(image|video|audio)\//.test(mediaMime || '')) {
    res.attachment(m.file_name || path.basename(file))
  }
  res.sendFile(file)
}))

// ---------------------------------------------------------------- logged in
api.use(requireAuth)

api.get('/me', (req, res) => res.json({ user: publicUser(req.user) }))
api.post('/logout', (req, res) => res.json({ ok: true })) // token is dropped by the client
api.post('/logout-all', json, h(async (req, res) => {
  const allUsers = req.user.role === 'admin' && req.body?.all_users === true
  if (allUsers) {
    await run('UPDATE users SET token_version = token_version + 1')
    await run('DELETE FROM device_tokens')
    inbox.disconnectUserSockets(null)
  } else {
    await run('UPDATE users SET token_version = token_version + 1 WHERE id = ?', req.user.id)
    await run('DELETE FROM device_tokens WHERE user_id = ?', req.user.id)
    inbox.disconnectUserSockets(req.user.id)
  }
  res.json({ ok: true })
}))

api.post('/devices', json, h(async (req, res) => {
  const token = str(req.body?.token, 512)
  if (!token) throw bad('token is required')
  await run(`INSERT INTO device_tokens (user_id, token, platform) VALUES (?, ?, ?)
       ON CONFLICT(token) DO UPDATE SET user_id = excluded.user_id, platform = excluded.platform`,
  req.user.id, token, str(req.body?.platform, 20) || null)
  res.json({ ok: true })
}))

api.delete('/devices', json, h(async (req, res) => {
  const token = str(req.body?.token, 512)
  if (token) await run('DELETE FROM device_tokens WHERE token = ? AND user_id = ?', token, req.user.id)
  res.json({ ok: true })
}))

// ---- conversations
const findConv = async (id) => {
  const c = await one('SELECT * FROM conversations WHERE id = ?', Number(id))
  if (!c) throw bad('Chat not found.', 404)
  return c
}

api.get('/conversations', h(async (req, res) => {
  const where = ['c.last_message_at IS NOT NULL']
  const params = []
  switch (req.query.filter) {
    case 'unread': where.push('c.unread_count > 0'); break
    case 'mine': where.push('c.assigned_user_id = ?'); params.push(req.user.id); break
    case 'unassigned': where.push('c.assigned_user_id IS NULL'); break
    case 'expired': where.push(`(c.last_incoming_at IS NULL OR c.last_incoming_at < ?)`); params.push(new Date(Date.now() - 86400000).toISOString()); break
    case 'resolved': where.push(`c.status = 'resolved'`); break
  }
  const search = str(req.query.search, 100)
  if (search) {
    const like = `%${search.replace(/[%_]/g, '')}%`
    const digits = search.replace(/\D+/g, '')
    where.push(`(c.last_message_preview LIKE ? OR ct.name LIKE ? OR ct.profile_name LIKE ?
      OR EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id AND m.body LIKE ?)
      ${digits ? 'OR ct.wa_id LIKE ?' : ''})`)
    params.push(like, like, like, like)
    if (digits) params.push(`%${digits}%`)
  }
  const page = Math.max(1, Number(req.query.page) || 1)
  const limit = Math.min(1000, Math.max(1, Number(req.query.limit) || 500))
  const offset = (page - 1) * limit
  const whereSql = where.join(' AND ')

  const [rows, totalRow, unreadRow] = await Promise.all([
    all(
      `SELECT c.*,
         ct.id AS _ct_id, ct.wa_id AS _ct_wa_id, ct.name AS _ct_name, ct.profile_name AS _ct_profile_name,
         ct.labels AS _ct_labels, ct.source AS _ct_source, ct.blocked AS _ct_blocked, ct.created_at AS _ct_created_at,
         u.id AS _u_id, u.name AS _u_name
       FROM conversations c
       JOIN contacts ct ON ct.id = c.contact_id
       LEFT JOIN users u ON u.id = c.assigned_user_id
       WHERE ${whereSql}
       ORDER BY c.last_message_at DESC
       LIMIT ? OFFSET ?`,
      ...params, limit, offset,
    ),
    one(
      `SELECT COUNT(*) AS n FROM conversations c JOIN contacts ct ON ct.id = c.contact_id WHERE ${whereSql}`,
      ...params,
    ),
    one('SELECT COUNT(*) AS n FROM conversations WHERE unread_count > 0'),
  ])

  const total = Number(totalRow?.n || 0)
  const data = await Promise.all(rows.map((r) => conversationResource(r, false, {
    contact: {
      id: r._ct_id,
      wa_id: r._ct_wa_id,
      name: r._ct_name,
      profile_name: r._ct_profile_name,
      labels: r._ct_labels,
      source: r._ct_source,
      blocked: r._ct_blocked,
      created_at: r._ct_created_at,
    },
    assignee: r._u_id ? { id: r._u_id, name: r._u_name } : null,
  })))

  res.json({
    data,
    counts: { unread: Number(unreadRow?.n || 0), total },
    meta: { page, limit, total, has_more: offset + rows.length < total },
  })
}))

api.post('/conversations', json, h(async (req, res) => {
  const phone = inbox.normalisePhone(str(req.body?.phone, 30))
  if (phone.length < 8 || phone.length > 15) throw bad('Enter a valid WhatsApp number with country code.')
  await run('INSERT OR IGNORE INTO contacts (wa_id, name, source) VALUES (?, ?, ?)', phone, str(req.body?.name, 120) || null, 'Added by staff')
  const contact = await one('SELECT * FROM contacts WHERE wa_id = ?', phone)
  await run('INSERT OR IGNORE INTO conversations (contact_id) VALUES (?)', contact.id)
  const conv = await one('SELECT * FROM conversations WHERE contact_id = ?', contact.id)
  if (!conv.last_message_at) {
    await run(`UPDATE conversations SET last_message_at = ?, last_message_preview = 'New chat', assigned_user_id = ? WHERE id = ?`,
      new Date().toISOString(), req.user.id, conv.id)
  }
  res.json({ data: await conversationResource(await findConv(conv.id)) })
}))

api.get('/conversations/:id', h(async (req, res) => res.json({ data: await conversationResource(await findConv(req.params.id), true) })))

api.patch('/conversations/:id', json, h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const b = req.body || {}
  if ('assigned_user_id' in b) {
    if (b.assigned_user_id !== null && !(await one('SELECT id FROM users WHERE id = ?', Number(b.assigned_user_id)))) throw bad('Unknown staff member.')
    await run('UPDATE conversations SET assigned_user_id = ? WHERE id = ?', b.assigned_user_id === null ? null : Number(b.assigned_user_id), conv.id)
  }
  if ('status' in b) {
    if (!['open', 'resolved'].includes(b.status)) throw bad('Invalid status.')
    await run('UPDATE conversations SET status = ? WHERE id = ?', b.status, conv.id)
  }
  await inbox.emitConversation(conv.id)
  res.json({ data: await conversationResource(await findConv(conv.id)) })
}))

api.post('/conversations/:id/read', h(async (req, res) => {
  await inbox.markConversationRead(await findConv(req.params.id))
  res.json({ ok: true })
}))

// ---- messages
api.get('/conversations/:id/messages', h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const before = Number(req.query.before) || null
  const limit = Math.min(500, Math.max(1, Number(req.query.limit) || 200))
  const rows = await all(
    `SELECT m.*,
       u.id AS _u_id, u.name AS _u_name,
       rm.id AS _rm_id, rm.wa_message_id AS _rm_wa_id, rm.direction AS _rm_dir,
       rm.type AS _rm_type, rm.body AS _rm_body, rm.file_name AS _rm_file_name,
       rm.media_path AS _rm_media_path, rm.media_id AS _rm_media_id, ru.name AS _rm_user_name
     FROM messages m
     LEFT JOIN users u ON u.id = m.user_id
     LEFT JOIN messages rm ON rm.wa_message_id = m.reply_to_wa_id
     LEFT JOIN users ru ON ru.id = rm.user_id
     WHERE m.conversation_id = ? ${before ? 'AND m.id < ?' : ''}
     ORDER BY m.id DESC
     LIMIT ?`,
    ...(before ? [conv.id, before, limit + 1] : [conv.id, limit + 1]),
  )
  const hasMore = rows.length > limit
  const pageRows = hasMore ? rows.slice(0, limit) : rows
  const data = await Promise.all(
    pageRows.reverse().map((r) => messageResource(
      r,
      r._u_id ? { id: r._u_id, name: r._u_name } : null,
      r._rm_id ? {
        id: r._rm_id,
        wa_message_id: r._rm_wa_id,
        direction: r._rm_dir,
        type: r._rm_type,
        body: r._rm_body,
        file_name: r._rm_file_name,
        media_path: r._rm_media_path,
        media_id: r._rm_media_id,
        user_name: r._rm_user_name,
      } : null,
    )),
  )
  res.json({ data, meta: { has_more: hasMore, limit } })
}))

/**
 * Send one of:
 *  text:     { text, reply_to }
 *  file:     multipart { file, caption, voice, reply_to }
 *  location: { location: { latitude, longitude, name, address }, reply_to }
 *  template: { template_id, params: [] }
 *  note:     { note }
 */
api.post('/conversations/:id/messages', upload.single('file'), json, h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const contact = await one('SELECT blocked FROM contacts WHERE id = ?', conv.contact_id)
  const b = req.body || {}
  const rawReply = str(b.reply_to, 200)
  const replyTo = rawReply && rawReply.startsWith('wamid.') ? rawReply : null
  try {
    if (contact.blocked && !b.note) throw bad('This contact is blocked.')
    let m
    if (str(b.note)) m = await inbox.addNote(conv, req.user.id, str(b.note))
    else if (req.file) {
      const voice = b.voice === '1' || b.voice === 'true' || b.voice === true
      m = await inbox.sendFile(conv, req.user.id, req.file, str(b.caption, 1024) || null, { replyTo, voice })
    } else if (b.location && typeof b.location === 'object') {
      m = await inbox.sendLocation(conv, req.user.id, b.location, replyTo)
    } else if (b.template_id) {
      const t = await one('SELECT * FROM templates WHERE id = ?', Number(b.template_id))
      if (!t) throw bad('Template not found.')
      const params = Array.isArray(b.params) ? b.params.map((p) => str(String(p), 1024)) : []
      if (params.length < inbox.templateParamCount(t)) throw bad('Fill all template values.')
      m = await inbox.sendTemplate(conv, req.user.id, t, params)
    } else if (str(b.text)) m = await inbox.sendText(conv, req.user.id, str(b.text), replyTo)
    else throw bad('Nothing to send.')
    res.status(201).json({ data: await messageResource(m) })
  } finally {
    if (req.file && fs.existsSync(req.file.path)) fs.unlink(req.file.path, () => {})
  }
}))

api.delete('/conversations/:id/messages/:messageId', h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const result = await inbox.deleteMessage(conv, Number(req.params.messageId))
  res.json(result)
}))

// ---- Google Maps URL / coordinate resolver for Send Location
function parseLocationFromText(raw) {
  const s = String(raw || '').trim()
  if (!s) return null
  // Exact pin coordinates in Google Maps URLs: !3d<lat>!4d<lng>
  const pin = s.match(/!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)/)
  const at = s.match(/@(-?\d+(?:\.\d+)?),\s*(-?\d+(?:\.\d+)?)/)
  const q = s.match(/[?&](?:q|ll|query|destination|center)=(-?\d+(?:\.\d+)?)(?:%2C|,)\s*(-?\d+(?:\.\d+)?)/i)
  const bare = s.match(/^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$/)
  const m = pin || q || at || bare
  if (!m) return null
  const latitude = Number(m[1])
  const longitude = Number(m[2])
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return null
  let name = ''
  const place = s.match(/\/maps\/place\/([^/@?]+)/i)
  if (place) {
    try { name = decodeURIComponent(place[1].replace(/\+/g, ' ')).trim() } catch {}
  }
  return { latitude, longitude, name }
}

const MAPS_HOSTS = new Set(['maps.app.goo.gl', 'goo.gl', 'maps.google.com', 'www.google.com', 'google.com', 'g.co'])

api.post('/resolve-location', json, h(async (req, res) => {
  const input = str(req.body?.input, 2000)
  if (!input) throw bad('Paste a Google Maps link or coordinates.')
  let parsed = parseLocationFromText(input)
  if (parsed) return res.json({ data: parsed })

  const urlMatch = input.match(/https?:\/\/\S+/i)
  if (!urlMatch) throw bad('Could not find coordinates in that text. Paste a Google Maps link or "lat, lng".')

  let target
  try { target = new URL(urlMatch[0]) } catch { throw bad('Invalid link.') }
  if (!MAPS_HOSTS.has(target.hostname.toLowerCase())) {
    throw bad('Only Google Maps links or "latitude, longitude" are supported.')
  }

  let currentUrl = target.toString()
  for (let hop = 0; hop < 5; hop++) {
    const r = await fetch(currentUrl, { redirect: 'manual', signal: AbortSignal.timeout(8000) })
    const loc = r.headers.get('location')
    if (!loc) {
      const body = await r.text().catch(() => '')
      parsed = parseLocationFromText(currentUrl) || parseLocationFromText(body)
      break
    }
    const nextUrl = new URL(loc, currentUrl)
    currentUrl = nextUrl.toString()
    parsed = parseLocationFromText(currentUrl)
    if (parsed) break
    if (!MAPS_HOSTS.has(nextUrl.hostname.toLowerCase()) && !nextUrl.hostname.toLowerCase().endsWith('.google.com')) break
  }

  if (!parsed) throw bad('Could not extract coordinates from that link. Copy the full Google Maps link or enter latitude & longitude.')
  res.json({ data: parsed })
}))

// ---- WhatsApp-style place search & reverse geocoding (OpenStreetMap Nominatim)
const GEO_HEADERS = {
  'User-Agent': 'WA-Patel-Inbox/1.0 (https://inbox.rpatellogistics.com)',
  'Accept-Language': 'en',
  Accept: 'application/json',
}

api.get('/location/search', h(async (req, res) => {
  const q = str(req.query.q, 200)
  if (q.length < 2) return res.json({ data: [] })

  // If user pasted coordinates or a Google Maps link into the search box, resolve directly
  const direct = parseLocationFromText(q)
  if (direct) {
    return res.json({
      data: [{
        name: direct.name || `${direct.latitude.toFixed(5)}, ${direct.longitude.toFixed(5)}`,
        address: direct.name || `${direct.latitude.toFixed(5)}, ${direct.longitude.toFixed(5)}`,
        latitude: direct.latitude,
        longitude: direct.longitude,
      }],
    })
  }

  const url = new URL('https://nominatim.openstreetmap.org/search')
  url.searchParams.set('format', 'jsonv2')
  url.searchParams.set('addressdetails', '1')
  url.searchParams.set('limit', '8')
  url.searchParams.set('q', q)
  const lat = Number(req.query.lat)
  const lng = Number(req.query.lng)
  if (Number.isFinite(lat) && Number.isFinite(lng) && Math.abs(lat) <= 90 && Math.abs(lng) <= 180) {
    url.searchParams.set('viewbox', `${lng - 0.5},${lat + 0.5},${lng + 0.5},${lat - 0.5}`)
  }

  const r = await fetch(url, { headers: GEO_HEADERS, signal: AbortSignal.timeout(8000) })
  if (!r.ok) return res.json({ data: [] })
  const items = await r.json().catch(() => [])
  const data = (Array.isArray(items) ? items : []).map((x) => {
    const parts = String(x.display_name || '').split(',').map((p) => p.trim()).filter(Boolean)
    const name = (x.name || parts[0] || 'Selected place').trim()
    const address = parts.slice(parts[0]?.toLowerCase() === name.toLowerCase() ? 1 : 0, 5).join(', ') || x.display_name || ''
    return {
      name,
      address,
      latitude: Number(x.lat),
      longitude: Number(x.lon),
    }
  }).filter((x) => Number.isFinite(x.latitude) && Number.isFinite(x.longitude))

  res.json({ data })
}))

api.get('/location/reverse', h(async (req, res) => {
  const lat = Number(req.query.lat)
  const lng = Number(req.query.lng)
  if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
    throw bad('Invalid coordinates.')
  }
  const url = new URL('https://nominatim.openstreetmap.org/reverse')
  url.searchParams.set('format', 'jsonv2')
  url.searchParams.set('lat', String(lat))
  url.searchParams.set('lon', String(lng))
  url.searchParams.set('zoom', '18')
  url.searchParams.set('addressdetails', '1')

  const r = await fetch(url, { headers: GEO_HEADERS, signal: AbortSignal.timeout(8000) })
  if (!r.ok) {
    return res.json({ data: { name: 'Dropped pin', address: `${lat.toFixed(5)}, ${lng.toFixed(5)}`, latitude: lat, longitude: lng } })
  }
  const j = await r.json().catch(() => ({}))
  const a = j.address || {}
  const name = (j.name || a.amenity || a.building || a.shop || a.office || a.road || a.neighbourhood || a.suburb || a.city || 'Selected location').trim()
  const addrParts = [a.house_number, a.road, a.neighbourhood || a.suburb, a.city || a.town || a.village, a.state, a.postcode].filter(Boolean)
  const address = addrParts.length ? addrParts.join(', ') : (j.display_name || `${lat.toFixed(5)}, ${lng.toFixed(5)}`)
  res.json({ data: { name, address, latitude: lat, longitude: lng } })
}))

// ---- contacts
const findContact = async (id) => {
  const c = await one('SELECT * FROM contacts WHERE id = ?', Number(id))
  if (!c) throw bad('Contact not found.', 404)
  return c
}

api.get('/contacts', h(async (req, res) => {
  const s = str(req.query.search, 100)
  const rows = s
    ? await all(`SELECT * FROM contacts WHERE name LIKE ? OR profile_name LIKE ? OR wa_id LIKE ? ORDER BY name LIMIT 200`, `%${s}%`, `%${s}%`, `%${s}%`)
    : await all('SELECT * FROM contacts ORDER BY name LIMIT 200')
  res.json({ data: await Promise.all(rows.map((c) => contactResource(c))) })
}))

api.patch('/contacts/:id', json, h(async (req, res) => {
  const c = await findContact(req.params.id)
  const b = req.body || {}
  if ('name' in b) await run('UPDATE contacts SET name = ? WHERE id = ?', str(b.name ?? '', 120) || null, c.id)
  if ('labels' in b) {
    if (!Array.isArray(b.labels)) throw bad('labels must be a list')
    await run('UPDATE contacts SET labels = ? WHERE id = ?', JSON.stringify([...new Set(b.labels.map((l) => str(String(l), 40)).filter(Boolean))].slice(0, 20)), c.id)
  }
  if ('blocked' in b) await run('UPDATE contacts SET blocked = ? WHERE id = ?', b.blocked ? 1 : 0, c.id)
  const conv = await one('SELECT id FROM conversations WHERE contact_id = ?', c.id)
  if (conv) await inbox.emitConversation(conv.id)
  res.json({ data: await contactResource(await findContact(c.id), true) })
}))

api.post('/contacts/:id/notes', json, h(async (req, res) => {
  const c = await findContact(req.params.id)
  const body = str(req.body?.body, 2000)
  if (!body) throw bad('Note is empty.')
  await run('INSERT INTO contact_notes (contact_id, user_id, body) VALUES (?, ?, ?)', c.id, req.user.id, body)
  res.json({ data: await contactResource(c, true) })
}))

// ---- templates
const templateList = async () => (await all('SELECT * FROM templates ORDER BY name')).map((t) => ({
  id: t.id, name: t.name, language: t.language, category: t.category, status: t.status,
  body: inbox.templateBody(t), param_count: inbox.templateParamCount(t),
}))

api.get('/templates', h(async (req, res) => res.json({ data: await templateList() })))

api.post('/templates/sync', h(async (req, res) => {
  const remote = await wa.fetchTemplates().catch((e) => { throw bad(e.message, 502) })
  for (const t of remote) {
    await run(`INSERT INTO templates (wa_template_id, name, language, category, status, components) VALUES (?, ?, ?, ?, ?, ?)
         ON CONFLICT(name, language) DO UPDATE SET wa_template_id = excluded.wa_template_id, category = excluded.category,
         status = excluded.status, components = excluded.components`,
    t.id || null, t.name, t.language, t.category || null, t.status || null, JSON.stringify(t.components || []))
  }
  res.json({ data: await templateList(), synced: remote.length })
}))

// ---- quick replies
api.get('/quick-replies', h(async (req, res) => res.json({ data: await all('SELECT id, title, body FROM quick_replies ORDER BY title') })))
api.post('/quick-replies', json, h(async (req, res) => {
  const title = str(req.body?.title, 60), body = str(req.body?.body)
  if (!title || !body) throw bad('Title and text are required.')
  const r = await run('INSERT INTO quick_replies (title, body) VALUES (?, ?)', title, body)
  res.json({ data: { id: Number(r.lastInsertRowid), title, body } })
}))
api.delete('/quick-replies/:id', h(async (req, res) => {
  await run('DELETE FROM quick_replies WHERE id = ?', Number(req.params.id))
  res.json({ ok: true })
}))

// ---- team (staff logins)
const adminOnly = (req) => { if (req.user.role !== 'admin') throw bad('Only admins can do this.', 403) }

const adminTeamItem = (u, onlineCounts, pushCounts) => ({
  ...publicUser(u),
  is_primary_admin: u.id === 1,
  online_devices: onlineCounts.get(u.id) || 0,
  push_devices: pushCounts.get(u.id) || 0,
})

api.get('/team', h(async (req, res) => {
  if (req.user.role !== 'admin') {
    const active = await all('SELECT * FROM users WHERE is_active = 1 ORDER BY name')
    return res.json({ data: active.map(publicUser) })
  }
  const [rows, pushRows] = await Promise.all([
    all(`SELECT * FROM users ORDER BY CASE WHEN id = 1 THEN 0 WHEN role = 'admin' THEN 1 ELSE 2 END, id ASC`),
    all('SELECT user_id, COUNT(*) AS n FROM device_tokens GROUP BY user_id'),
  ])
  const onlineCounts = inbox.getOnlineCountsByUser()
  const pushCounts = new Map(pushRows.map((r) => [Number(r.user_id), Number(r.n || 0)]))
  res.json({ data: rows.map((u) => adminTeamItem(u, onlineCounts, pushCounts)) })
}))

api.post('/team', json, h(async (req, res) => {
  adminOnly(req)
  const name = str(req.body?.name, 120), email = str(req.body?.email, 200).toLowerCase()
  const password = typeof req.body?.password === 'string' ? req.body.password : ''
  const role = 'agent'
  if (!name || !/^\S+@\S+\.\S+$/.test(email)) throw bad('Name and a valid email are required.')
  if (password.length < 8) throw bad('Password must be at least 8 characters.')
  if (await one('SELECT id FROM users WHERE email = ?', email)) throw bad('This email already has a login.')
  const r = await run('INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?)', name, email, await bcrypt.hash(password, 12), role)
  const created = await one('SELECT * FROM users WHERE id = ?', Number(r.lastInsertRowid))
  res.json({ data: adminTeamItem(created, inbox.getOnlineCountsByUser(), new Map()) })
}))

api.patch('/team/:id', json, h(async (req, res) => {
  adminOnly(req)
  const u = await one('SELECT * FROM users WHERE id = ?', Number(req.params.id))
  if (!u) throw bad('User not found.', 404)
  const b = req.body || {}
  let revokeDevices = false

  if (typeof b.name === 'string' && str(b.name, 120)) {
    await run('UPDATE users SET name = ? WHERE id = ?', str(b.name, 120), u.id)
  }
  if (typeof b.email === 'string') {
    const email = str(b.email, 200).toLowerCase()
    if (!/^\S+@\S+\.\S+$/.test(email)) throw bad('Enter a valid email / login ID.')
    if (email !== u.email.toLowerCase()) {
      if (await one('SELECT id FROM users WHERE email = ? AND id != ?', email, u.id)) {
        throw bad('This email already has a login.')
      }
      await run('UPDATE users SET email = ? WHERE id = ?', email, u.id)
      revokeDevices = true
    }
  }
  if (b.role) {
    if (u.id === 1 && b.role !== 'admin') throw bad('Permanent admin account cannot be demoted.')
    if (u.id !== 1) await run('UPDATE users SET role = ? WHERE id = ?', 'agent', u.id)
  }
  if (typeof b.password === 'string' && b.password.length > 0) {
    if (b.password.length < 8) throw bad('Password must be at least 8 characters.')
    await run('UPDATE users SET password_hash = ? WHERE id = ?', await bcrypt.hash(b.password, 12), u.id)
    revokeDevices = true
  }
  if ('is_active' in b) {
    if (u.id === 1 && !b.is_active) throw bad('Permanent admin account cannot be disabled.')
    await run('UPDATE users SET is_active = ? WHERE id = ?', b.is_active ? 1 : 0, u.id)
    if (!b.is_active) revokeDevices = true
  }

  if (revokeDevices) {
    await run('UPDATE users SET token_version = token_version + 1 WHERE id = ?', u.id)
    await run('DELETE FROM device_tokens WHERE user_id = ?', u.id)
    inbox.disconnectUserSockets(u.id)
  }

  const updated = await one('SELECT * FROM users WHERE id = ?', u.id)
  const pushRow = await one('SELECT COUNT(*) AS n FROM device_tokens WHERE user_id = ?', u.id)
  const pushCounts = new Map([[u.id, Number(pushRow?.n || 0)]])
  res.json({ data: adminTeamItem(updated, inbox.getOnlineCountsByUser(), pushCounts) })
}))

api.post('/team/:id/logout-devices', h(async (req, res) => {
  adminOnly(req)
  const u = await one('SELECT * FROM users WHERE id = ?', Number(req.params.id))
  if (!u) throw bad('User not found.', 404)
  await run('UPDATE users SET token_version = token_version + 1 WHERE id = ?', u.id)
  await run('DELETE FROM device_tokens WHERE user_id = ?', u.id)
  const disconnected = inbox.disconnectUserSockets(u.id)
  res.json({ ok: true, disconnected })
}))

api.delete('/team/:id', h(async (req, res) => {
  adminOnly(req)
  const u = await one('SELECT * FROM users WHERE id = ?', Number(req.params.id))
  if (!u) throw bad('User not found.', 404)
  if (u.id === 1 || u.role === 'admin') throw bad('Permanent admin account cannot be deleted.')
  inbox.disconnectUserSockets(u.id)
  await run('DELETE FROM device_tokens WHERE user_id = ?', u.id)
  await run('DELETE FROM users WHERE id = ?', u.id)
  res.json({ ok: true })
}))

// ---- WhatsApp Business Calling
api.get('/calls/active', (req, res) => res.json({ data: calls.listActiveCalls() }))

api.post('/conversations/:id/call-permission', json, h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const text = str(req.body?.text, 500) || undefined
  const m = await calls.requestCallPermission(conv, req.user.id, text)
  res.json({ data: await messageResource(m) })
}))

api.post('/conversations/:id/call', json, h(async (req, res) => {
  const conv = await findConv(req.params.id)
  const sdp = typeof req.body?.sdp === 'string' ? req.body.sdp : ''
  if (!sdp) throw bad('WebRTC SDP offer is required.')
  const data = await calls.startOutgoingCall(conv, req.user.id, sdp).catch((e) => { throw bad(e.message, e.status || 422) })
  res.json({ data })
}))

api.post('/calls/:callId/accept', json, h(async (req, res) => {
  const sdp = typeof req.body?.sdp === 'string' ? req.body.sdp : ''
  if (!sdp) throw bad('WebRTC SDP answer is required.')
  const data = await calls.acceptIncomingCall(req.params.callId, sdp, req.user.id).catch((e) => { throw bad(e.message, e.status || 422) })
  res.json({ data })
}))

api.post('/calls/:callId/reject', h(async (req, res) => {
  const data = await calls.rejectIncomingCall(req.params.callId, req.user.id)
  res.json({ data })
}))

api.post('/calls/:callId/terminate', h(async (req, res) => {
  const data = await calls.terminateCall(req.params.callId, req.user.id)
  res.json({ data })
}))
