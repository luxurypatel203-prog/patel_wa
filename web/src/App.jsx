import { useEffect, useState } from 'react'
import { api, setToken, getToken, DEMO } from './api.js'
import Login from './Login.jsx'
import Inbox from './Inbox.jsx'

export default function App() {
  const [user, setUser] = useState(null)
  const [checking, setChecking] = useState(!!getToken() || DEMO)

  useEffect(() => {
    if (!getToken() && !DEMO) return
    api.get('/me').then((r) => setUser(r.user)).catch(() => setToken(null)).finally(() => setChecking(false))
  }, [])

  useEffect(() => {
    const out = () => setUser(null)
    window.addEventListener('auth:logout', out)
    return () => window.removeEventListener('auth:logout', out)
  }, [])

  const logout = async () => {
    try { await api.post('/logout') } catch { /* token already invalid */ }
    setToken(null)
    setUser(null)
  }

  if (checking) return <div className="splash">Loading…</div>
  if (!user) return <Login onLogin={(token, u) => { setToken(token); setUser(u) }} />
  return <Inbox user={user} onLogout={logout} />
}
