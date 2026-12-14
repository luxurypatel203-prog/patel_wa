import jwt from 'jsonwebtoken'
import { config } from './config.js'
import { one } from './db.js'

export function issueToken(user) {
  return jwt.sign({ sub: user.id, v: user.token_version }, config.jwtSecret, { expiresIn: '30d' })
}

/** Returns the active user for a token, or null. */
export async function userFromToken(token) {
  try {
    const p = jwt.verify(token, config.jwtSecret)
    const u = await one('SELECT * FROM users WHERE id = ?', p.sub)
    if (!u || !u.is_active || u.token_version !== p.v) return null
    return u
  } catch {
    return null
  }
}

export async function requireAuth(req, res, next) {
  try {
    const h = req.headers.authorization || ''
    const user = h.startsWith('Bearer ') ? await userFromToken(h.slice(7)) : null
    if (!user) return res.status(401).json({ message: 'Unauthenticated.' })
    req.user = user
    next()
  } catch (e) {
    next(e)
  }
}

export const publicUser = (u) => ({ id: u.id, name: u.name, email: u.email, role: u.role, is_active: !!u.is_active })
