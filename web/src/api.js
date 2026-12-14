// Small API client for the Laravel backend. In demo mode it uses fake data instead.
import { mockApi } from './mock.js'

export const DEMO = import.meta.env.VITE_DEMO === 'true'
// Dev (npm run dev): Node server on localhost:8000. Built portal: same address as the server.
export const API_URL = (import.meta.env.VITE_API_URL ?? (import.meta.env.DEV ? 'http://localhost:8000' : '')).replace(/\/$/, '')

const TOKEN_KEY = 'wa_inbox_token'
export const getToken = () => localStorage.getItem(TOKEN_KEY)
export const setToken = (t) => (t ? localStorage.setItem(TOKEN_KEY, t) : localStorage.removeItem(TOKEN_KEY))

export class ApiError extends Error {
  constructor(message, status, errors) {
    super(message)
    this.status = status
    this.errors = errors
  }
}

async function request(method, path, body) {
  if (DEMO) return mockApi(method, path, body)

  const headers = { Accept: 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`

  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }

  const res = await fetch(`${API_URL}/api${path}`, { method, headers, body: payload })
  const data = res.status === 204 ? null : await res.json().catch(() => null)

  if (res.status === 401) {
    setToken(null)
    window.dispatchEvent(new Event('auth:logout'))
  }
  if (!res.ok) {
    const first = data?.errors && Object.values(data.errors)[0]?.[0]
    throw new ApiError(first || data?.message || `Request failed (${res.status})`, res.status, data?.errors)
  }
  return data
}

export const api = {
  get: (p) => request('GET', p),
  post: (p, b) => request('POST', p, b),
  patch: (p, b) => request('PATCH', p, b),
  del: (p) => request('DELETE', p),
}
