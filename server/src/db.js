// Database layer: uses Turso (libSQL over HTTPS) when TURSO_DATABASE_URL is set,
// otherwise falls back to built-in local SQLite (node:sqlite) for dev/offline use.
import fs from 'node:fs'
import path from 'node:path'
import { AsyncLocalStorage } from 'node:async_hooks'
import { createClient } from '@libsql/client/http'
import { DatabaseSync } from 'node:sqlite'
import { config } from './config.js'

const txStore = new AsyncLocalStorage()
const useTurso = !!config.tursoUrl

let tursoClient = null
let localDb = null
let localTxLock = Promise.resolve()

const SCHEMA_STATEMENTS = [
  `CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    email TEXT NOT NULL UNIQUE COLLATE NOCASE,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL DEFAULT 'agent',
    is_active INTEGER NOT NULL DEFAULT 1,
    token_version INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
  )`,
  `CREATE TABLE IF NOT EXISTS contacts (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    wa_id TEXT NOT NULL UNIQUE,
    name TEXT,
    profile_name TEXT,
    labels TEXT NOT NULL DEFAULT '[]',
    source TEXT,
    blocked INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
  )`,
  `CREATE TABLE IF NOT EXISTS conversations (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    contact_id INTEGER NOT NULL UNIQUE REFERENCES contacts(id) ON DELETE CASCADE,
    assigned_user_id INTEGER REFERENCES users(id) ON DELETE SET NULL,
    status TEXT NOT NULL DEFAULT 'open',
    unread_count INTEGER NOT NULL DEFAULT 0,
    last_message_preview TEXT,
    last_message_at TEXT,
    last_incoming_at TEXT
  )`,
  `CREATE INDEX IF NOT EXISTS conversations_last ON conversations(last_message_at)`,
  `CREATE TABLE IF NOT EXISTS messages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    conversation_id INTEGER NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    direction TEXT NOT NULL,
    wa_message_id TEXT UNIQUE,
    type TEXT NOT NULL DEFAULT 'text',
    body TEXT,
    media_id TEXT,
    media_path TEXT,
    media_mime TEXT,
    file_name TEXT,
    file_size INTEGER,
    status TEXT NOT NULL DEFAULT 'pending',
    error TEXT,
    reply_to_wa_id TEXT,
    user_id INTEGER REFERENCES users(id) ON DELETE SET NULL,
    payload TEXT,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
  )`,
  `CREATE INDEX IF NOT EXISTS messages_conv ON messages(conversation_id, id)`,
  `CREATE TABLE IF NOT EXISTS contact_notes (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    contact_id INTEGER NOT NULL REFERENCES contacts(id) ON DELETE CASCADE,
    user_id INTEGER REFERENCES users(id) ON DELETE SET NULL,
    body TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
  )`,
  `CREATE TABLE IF NOT EXISTS templates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    wa_template_id TEXT,
    name TEXT NOT NULL,
    language TEXT NOT NULL,
    category TEXT,
    status TEXT,
    components TEXT NOT NULL DEFAULT '[]',
    UNIQUE(name, language)
  )`,
  `CREATE TABLE IF NOT EXISTS quick_replies (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    title TEXT NOT NULL,
    body TEXT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS device_tokens (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token TEXT NOT NULL UNIQUE,
    platform TEXT
  )`,
]

function normalizeArgs(params) {
  return params.map((v) => (v === undefined ? null : v))
}

function rowToObject(columns, row) {
  const obj = {}
  for (let i = 0; i < columns.length; i++) {
    obj[columns[i]] = row[i]
  }
  return obj
}

function getClient() {
  if (useTurso) {
    if (!tursoClient) {
      const url = config.tursoUrl.replace(/^libsql:\/\//i, 'https://')
      tursoClient = createClient({
        url,
        authToken: config.tursoAuthToken || undefined,
        intMode: 'number',
      })
    }
    return tursoClient
  }
  if (!localDb) {
    fs.mkdirSync(path.dirname(config.dbFile), { recursive: true })
    localDb = new DatabaseSync(config.dbFile)
    localDb.exec('PRAGMA journal_mode = WAL; PRAGMA foreign_keys = ON; PRAGMA busy_timeout = 5000;')
  }
  return localDb
}

let initialized = false

/** Initializes tables and default quick replies once before serving requests. */
export async function initDb() {
  if (initialized) return
  if (useTurso) {
    const client = getClient()
    await client.batch(['PRAGMA foreign_keys = ON', ...SCHEMA_STATEMENTS], 'write')
    const countRow = await one('SELECT COUNT(*) AS n FROM quick_replies')
    if (Number(countRow?.n || 0) === 0) {
      await client.batch([
        { sql: 'INSERT INTO quick_replies (title, body) VALUES (?, ?)', args: ['Greeting', 'Hi! Thanks for reaching out. How can we help you today?'] },
        { sql: 'INSERT INTO quick_replies (title, body) VALUES (?, ?)', args: ['Pricing', 'Sure, please share your requirements and we will send you a quote.'] },
        { sql: 'INSERT INTO quick_replies (title, body) VALUES (?, ?)', args: ['Book a call', 'Would you like to book a quick call? Please share a time that suits you.'] },
      ], 'write')
    }
  } else {
    const db = getClient()
    for (const stmt of SCHEMA_STATEMENTS) db.exec(stmt)
    const countRow = db.prepare('SELECT COUNT(*) AS n FROM quick_replies').get()
    if (Number(countRow?.n || 0) === 0) {
      const ins = db.prepare('INSERT INTO quick_replies (title, body) VALUES (?, ?)')
      ins.run('Greeting', 'Hi! Thanks for reaching out. How can we help you today?')
      ins.run('Pricing', 'Sure, please share your requirements and we will send you a quote.')
      ins.run('Book a call', 'Would you like to book a quick call? Please share a time that suits you.')
    }
  }
  initialized = true
}

export const isTursoEnabled = () => useTurso
export const nowIso = () => new Date().toISOString()

export async function one(sql, ...p) {
  const args = normalizeArgs(p)
  if (useTurso) {
    const target = txStore.getStore() || getClient()
    const rs = await target.execute({ sql, args })
    return rs.rows.length ? rowToObject(rs.columns, rs.rows[0]) : undefined
  }
  return getClient().prepare(sql).get(...args)
}

export async function all(sql, ...p) {
  const args = normalizeArgs(p)
  if (useTurso) {
    const target = txStore.getStore() || getClient()
    const rs = await target.execute({ sql, args })
    return rs.rows.map((r) => rowToObject(rs.columns, r))
  }
  return getClient().prepare(sql).all(...args)
}

export async function run(sql, ...p) {
  const args = normalizeArgs(p)
  if (useTurso) {
    const target = txStore.getStore() || getClient()
    const rs = await target.execute({ sql, args })
    return {
      lastInsertRowid: rs.lastInsertRowid !== undefined ? Number(rs.lastInsertRowid) : 0,
      changes: rs.rowsAffected ?? 0,
    }
  }
  return getClient().prepare(sql).run(...args)
}

export async function tx(fn) {
  if (txStore.getStore()) {
    return fn()
  }
  if (useTurso) {
    const t = await getClient().transaction('write')
    try {
      const res = await txStore.run(t, fn)
      await t.commit()
      return res
    } catch (e) {
      try { await t.rollback() } catch {}
      throw e
    } finally {
      t.close()
    }
  }
  const execLocal = async () => {
    const db = getClient()
    db.exec('BEGIN')
    try {
      const res = await txStore.run('local', fn)
      db.exec('COMMIT')
      return res
    } catch (e) {
      try { db.exec('ROLLBACK') } catch {}
      throw e
    }
  }
  const next = localTxLock.then(execLocal, execLocal)
  localTxLock = next.catch(() => {})
  return next
}
