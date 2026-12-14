// Create or reset a login from the command line:
//   npm run create-admin -- "Name" email@example.com password123 [admin|agent]
import bcrypt from 'bcryptjs'
import { initDb, one, run } from './db.js'

const [name, email, password, role = 'admin'] = process.argv.slice(2)
if (!name || !email || !password || password.length < 8) {
  console.log('Usage: npm run create-admin -- "Name" email@example.com password123 [admin|agent]')
  process.exit(1)
}
await initDb()
const hash = bcrypt.hashSync(password, 12)
const existing = await one('SELECT id FROM users WHERE email = ?', email.toLowerCase())
if (existing) {
  await run('UPDATE users SET name = ?, password_hash = ?, role = ?, is_active = 1, token_version = token_version + 1 WHERE id = ?', name, hash, role, existing.id)
  console.log('Login updated:', email)
} else {
  await run('INSERT INTO users (name, email, password_hash, role) VALUES (?, ?, ?, ?)', name, email.toLowerCase(), hash, role === 'agent' ? 'agent' : 'admin')
  console.log('Login created:', email)
}
