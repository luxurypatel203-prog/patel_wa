// Entry point: npm start
import fs from 'node:fs'
import http from 'node:http'
import path from 'node:path'
import express from 'express'
import cors from 'cors'
import bcrypt from 'bcryptjs'
import { Server } from 'socket.io'
import { config, checkConfig } from './config.js'
import { all, initDb, isTursoEnabled, one, run } from './db.js'
import { api } from './api.js'
import { webhookRouter } from './webhook.js'
import { userFromToken } from './auth.js'
import { setIo } from './inbox.js'

if (config.jwtSecret.length < 32) {
  console.error('\n  APP_SECRET_KEY is missing or too short in server/settings.env (needs 32+ characters).\n')
  process.exit(1)
}
fs.mkdirSync(config.storageDir, { recursive: true })

await initDb()

// First admin login from .env (only when there are no users yet)
if ((await one('SELECT COUNT(*) AS n FROM users')).n === 0) {
  if (config.admin.email && config.admin.password.length >= 8) {
    await run('INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?)',
      config.admin.name, config.admin.email.toLowerCase(), bcrypt.hashSync(config.admin.password, 12), 'admin')
    console.log(`  Admin login created: ${config.admin.email}`)
  } else {
    console.warn('  No users yet. Set ADMIN_EMAIL and ADMIN_PASSWORD (8+ chars) in server/settings.env and restart.')
  }
}

const app = express()
app.set('trust proxy', 1)
app.disable('x-powered-by')

const corsOptions = { origin: config.corsOrigins, credentials: false }

// Meta webhook (custom path) — must come before any JSON body parser (signature uses the raw body)
app.use(webhookRouter)

app.use('/api', cors(corsOptions), api)

app.get('/health', (req, res) => res.json({ ok: true }))

// Serve the built React portal (web/dist) from the same server, if it exists
if (fs.existsSync(path.join(config.webDist, 'index.html'))) {
  app.use(express.static(config.webDist, { index: false, maxAge: '1h' }))
  app.get(/^\/(?!api\/|socket\.io\/).*/, (req, res) => res.sendFile(path.join(config.webDist, 'index.html')))
}

// Errors -> JSON
app.use((err, req, res, next) => {
  if (res.headersSent) return next(err)
  if (err.code === 'LIMIT_FILE_SIZE') return res.status(413).json({ message: 'File is larger than 100 MB.' })
  const status = err.status || 500
  if (status >= 500) console.error(err)
  res.status(status).json({ message: status >= 500 ? 'Server error. Check the server window for details.' : err.message })
})

// ---- realtime (Socket.io). Clients connect with { auth: { token } }
const server = http.createServer(app)
const io = new Server(server, { cors: corsOptions })
io.use(async (socket, next) => {
  const user = await userFromToken(socket.handshake.auth?.token || '')
  if (!user) return next(new Error('unauthorized'))
  socket.data.user = user
  socket.data.tokenVersion = user.token_version
  next()
})
io.on('connection', (socket) => socket.join('inbox'))
setIo(io)

// Periodically evict connected sockets whose account was deactivated or logged out directly in DB
const socketAuthTimer = setInterval(async () => {
  if (io.sockets.sockets.size === 0) return
  try {
    const rows = await all('SELECT id, is_active, token_version FROM users')
    const byId = new Map(rows.map((u) => [u.id, u]))
    for (const socket of io.sockets.sockets.values()) {
      const u = byId.get(socket.data.user?.id)
      if (!u || !u.is_active || u.token_version !== socket.data.tokenVersion) {
        socket.emit('auth.logout')
        socket.disconnect(true)
      }
    }
  } catch (e) {
    console.warn('[socket-auth]', e.message)
  }
}, 30000)
socketAuthTimer.unref()

server.listen(config.port, () => {
  console.log(`\n  Chat Inbox server running on ${config.appUrl}`)
  console.log(`  Database:           ${isTursoEnabled() ? 'Turso (cloud libSQL)' : config.dbFile}`)
  console.log(`  Meta callback URL:  ${config.appUrl}${config.webhookPath}`)
  console.log(`  Verify token:       (WHATSAPP_VERIFY_TOKEN in server/settings.env)\n`)
  for (const p of checkConfig()) console.warn('  ! ' + p)
})
