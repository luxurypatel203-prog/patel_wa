// One-time migration: copies existing local SQLite rows into Turso (preserving exact IDs).
// Usage: TURSO_DATABASE_URL=... TURSO_AUTH_TOKEN=... node --env-file-if-exists=settings.env src/migrateToTurso.js
import fs from 'node:fs'
import { DatabaseSync } from 'node:sqlite'
import { createClient } from '@libsql/client/http'
import { config } from './config.js'
import { initDb } from './db.js'

if (!config.tursoUrl) {
  console.error('TURSO_DATABASE_URL is required.')
  process.exit(1)
}
if (!fs.existsSync(config.dbFile)) {
  console.error('Local database file not found:', config.dbFile)
  process.exit(1)
}

await initDb()

const localDb = new DatabaseSync(config.dbFile)
try {
  localDb.exec('PRAGMA wal_checkpoint(TRUNCATE);')
} catch (e) {
  console.warn('WAL checkpoint note:', e.message)
}

const remote = createClient({
  url: config.tursoUrl.replace(/^libsql:\/\//i, 'https://'),
  authToken: config.tursoAuthToken || undefined,
  intMode: 'number',
})

const TABLES = [
  { name: 'users', cols: ['id', 'name', 'email', 'password_hash', 'role', 'is_active', 'token_version', 'created_at'] },
  { name: 'contacts', cols: ['id', 'wa_id', 'name', 'profile_name', 'labels', 'source', 'blocked', 'created_at'] },
  { name: 'conversations', cols: ['id', 'contact_id', 'assigned_user_id', 'status', 'unread_count', 'last_message_preview', 'last_message_at', 'last_incoming_at'] },
  { name: 'messages', cols: ['id', 'conversation_id', 'direction', 'wa_message_id', 'type', 'body', 'media_id', 'media_path', 'media_mime', 'file_name', 'file_size', 'status', 'error', 'reply_to_wa_id', 'user_id', 'payload', 'created_at'] },
  { name: 'contact_notes', cols: ['id', 'contact_id', 'user_id', 'body', 'created_at'] },
  { name: 'templates', cols: ['id', 'wa_template_id', 'name', 'language', 'category', 'status', 'components'] },
  { name: 'quick_replies', cols: ['id', 'title', 'body'] },
  { name: 'device_tokens', cols: ['id', 'user_id', 'token', 'platform'] },
]

for (const table of TABLES) {
  const rows = localDb.prepare(`SELECT ${table.cols.join(', ')} FROM ${table.name} ORDER BY id ASC`).all()
  const placeholders = table.cols.map(() => '?').join(', ')
  const sql = `INSERT OR IGNORE INTO ${table.name} (${table.cols.join(', ')}) VALUES (${placeholders})`
  for (let i = 0; i < rows.length; i += 40) {
    const chunk = rows.slice(i, i + 40).map((row) => ({
      sql,
      args: table.cols.map((c) => (row[c] === undefined ? null : row[c])),
    }))
    await remote.batch(chunk, 'write')
  }
  const countRs = await remote.execute(`SELECT COUNT(*) AS n FROM ${table.name}`)
  console.log(`${table.name}: local=${rows.length} remote=${countRs.rows[0].n}`)
}

const seqRows = localDb.prepare('SELECT name, seq FROM sqlite_sequence').all()
for (const s of seqRows) {
  const existing = await remote.execute({ sql: 'SELECT seq FROM sqlite_sequence WHERE name = ?', args: [s.name] })
  if (existing.rows.length) {
    await remote.execute({ sql: 'UPDATE sqlite_sequence SET seq = MAX(seq, ?) WHERE name = ?', args: [s.seq, s.name] })
  }
}
console.log('Migration complete.')
