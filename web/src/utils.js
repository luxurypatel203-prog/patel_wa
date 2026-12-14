export const initials = (name = '') =>
  name.replace(/^\+/, '').split(/\s+/).filter(Boolean).map((w) => w[0]).join('').slice(0, 2).toUpperCase() || '#'

const PALETTE = [['#FDE7D3', '#8A4A12'], ['#E3EEFF', '#1A4FA0'], ['#E7F3EF', '#0B5E4C'], ['#F3E8FF', '#6B2FB3'], ['#FFE4E6', '#A11D33'], ['#FFF4D6', '#7A5300']]
export const avatarColors = (id = 0) => PALETTE[id % PALETTE.length]

const LABEL_COLORS = { 'New lead': ['#E3EEFF', '#1A4FA0'], Paid: ['#DDF5E6', '#11643A'], 'Follow-up': ['#FFF4D6', '#7A5300'], Support: ['#F3E8FF', '#6B2FB3'] }
export const labelColors = (l) => LABEL_COLORS[l] || ['#F0F2F5', '#3B4A54']
export const LABEL_OPTIONS = ['New lead', 'Follow-up', 'Paid', 'Support']

export function listTime(iso) {
  if (!iso) return ''
  const d = new Date(iso)
  const now = new Date()
  const days = Math.floor((new Date(now.toDateString()) - new Date(d.toDateString())) / 86400000)
  if (days === 0) return d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' })
  if (days === 1) return 'Yesterday'
  if (days < 7) return d.toLocaleDateString([], { weekday: 'short' })
  return d.toLocaleDateString([], { day: '2-digit', month: 'short' })
}

export const clockTime = (iso) => (iso ? new Date(iso).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }) : '')

export function dayLabel(iso) {
  const d = new Date(iso)
  const days = Math.floor((new Date(new Date().toDateString()) - new Date(d.toDateString())) / 86400000)
  if (days === 0) return 'Today'
  if (days === 1) return 'Yesterday'
  return d.toLocaleDateString([], { day: 'numeric', month: 'long', year: 'numeric' })
}

export function windowLeft(iso) {
  if (!iso) return null
  const ms = new Date(iso) - Date.now()
  if (ms <= 0) return null
  const h = Math.floor(ms / 3600000)
  const m = Math.floor((ms % 3600000) / 60000)
  return `${h}h ${m}m`
}

export const fileSize = (b) => (!b ? '' : b > 1048576 ? `${(b / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(b / 1024))} KB`)
