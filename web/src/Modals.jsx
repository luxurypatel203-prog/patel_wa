import { useEffect, useRef, useState } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { IconLocate, IconLogout, IconPin, IconPlus, IconRefresh, IconSearch, IconSend, IconTrash, IconX } from './icons.jsx'

function Modal({ title, onClose, children }) {
  return (
    <div className="modal-backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="modal" role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal-head">
          <h2>{title}</h2>
          <button className="icon-btn" aria-label="Close" onClick={onClose}><IconX /></button>
        </div>
        {children}
      </div>
    </div>
  )
}

export function TemplateModal({ templates, contactName, onSync, onClose, onSend }) {
  const approved = templates.filter((t) => !t.status || t.status === 'APPROVED')
  const [selected, setSelected] = useState(approved[0] || null)
  const [params, setParams] = useState(() => Array(approved[0]?.param_count || 0).fill(''))
  const [busy, setBusy] = useState(false)

  const pick = (t) => { setSelected(t); setParams(Array(t.param_count).fill('')) }
  const preview = selected ? params.reduce((s, v, i) => s.replaceAll(`{{${i + 1}}}`, v || `{{${i + 1}}}`), selected.body) : ''

  return (
    <Modal title={`Send template to ${contactName}`} onClose={onClose}>
      <div className="tpl-layout">
        <div className="tpl-list">
          <button className="link-btn" onClick={async () => { setBusy(true); await onSync(); setBusy(false) }} disabled={busy}>
            <IconRefresh size={16} /> {busy ? 'Syncing…' : 'Sync from Meta'}
          </button>
          {approved.length === 0 && <p className="muted small">No approved templates yet. Create them in WhatsApp Manager, then press Sync.</p>}
          {approved.map((t) => (
            <button key={t.id} className={`tpl-item ${selected?.id === t.id ? 'on' : ''}`} onClick={() => pick(t)}>
              <div className="tpl-name">{t.name}</div>
              <div className="muted small">{t.category} · {t.language}</div>
            </button>
          ))}
        </div>
        <div className="tpl-detail">
          {selected ? (
            <>
              <div className="bubble out" style={{ alignSelf: 'flex-start', maxWidth: '100%' }}>
                <div className="bubble-text" style={{ whiteSpace: 'pre-wrap' }}>{preview}</div>
              </div>
              {Array.from({ length: selected.param_count }).map((_, i) => (
                <label key={i} className="field">
                  <span>{`Value for {{${i + 1}}}`}</span>
                  <input value={params[i] || ''} onChange={(e) => setParams((p) => { const n = [...p]; n[i] = e.target.value; return n })} />
                </label>
              ))}
              <p className="muted small">Template messages are charged by Meta. They can be sent even when the 24-hour window is closed.</p>
              <button
                className="btn-primary"
                disabled={busy || params.some((p) => !p.trim())}
                onClick={async () => { setBusy(true); await onSend(selected.id, params); setBusy(false) }}
              >Send template</button>
            </>
          ) : <p className="muted">Pick a template.</p>}
        </div>
      </div>
    </Modal>
  )
}

export function NewChatModal({ onClose, onStart }) {
  const [phone, setPhone] = useState('')
  const [name, setName] = useState('')
  return (
    <Modal title="New chat" onClose={onClose}>
      <form className="stack" onSubmit={(e) => { e.preventDefault(); onStart({ phone, name }) }}>
        <label className="field">
          <span>WhatsApp number (with country code)</span>
          <input value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+91 98765 43210" required />
        </label>
        <label className="field">
          <span>Name (optional)</span>
          <input value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        <p className="muted small">WhatsApp only allows a template as the first message to a new customer.</p>
        <button className="btn-primary">Continue to template</button>
      </form>
    </Modal>
  )
}

export function AdminUsersModal({ currentUser, onClose, api, onTeamChanged, onToast }) {
  const [users, setUsers] = useState([])
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState(null)
  const [err, setErr] = useState('')

  // Edit state
  const [editId, setEditId] = useState(null)
  const [editName, setEditName] = useState('')
  const [editEmail, setEditEmail] = useState('')
  const [editPassword, setEditPassword] = useState('')
  const [showEditPw, setShowEditPw] = useState(false)

  // Add user state
  const [addOpen, setAddOpen] = useState(false)
  const [newName, setNewName] = useState('')
  const [newEmail, setNewEmail] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [showNewPw, setShowNewPw] = useState(false)
  const [adding, setAdding] = useState(false)

  const loadUsers = async () => {
    setLoading(true)
    setErr('')
    try {
      const r = await api.get('/team')
      setUsers(r.data || [])
      onTeamChanged?.(r.data || [])
    } catch (e) {
      setErr(e.message || 'Failed to load users.')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { loadUsers() }, [])

  const startEdit = (u) => {
    setErr('')
    setEditId(u.id)
    setEditName(u.name || '')
    setEditEmail(u.email || '')
    setEditPassword('')
    setShowEditPw(false)
  }

  const saveEdit = async (e, u) => {
    e.preventDefault()
    setBusyId(u.id)
    setErr('')
    try {
      const body = { name: editName.trim(), email: editEmail.trim() }
      if (editPassword) body.password = editPassword
      await api.patch(`/team/${u.id}`, body)
      setEditId(null)
      setEditPassword('')
      onToast?.(`Updated login details for ${body.email}`)
      await loadUsers()
    } catch (ex) {
      setErr(ex.message || 'Could not update user.')
    } finally {
      setBusyId(null)
    }
  }

  const logoutUserDevices = async (u) => {
    setBusyId(u.id)
    setErr('')
    try {
      await api.post(`/team/${u.id}/logout-devices`, {})
      onToast?.(`Logged out all devices for ${u.email}`)
      if (u.id === currentUser?.id) {
        window.dispatchEvent(new Event('auth:logout'))
        return
      }
      await loadUsers()
    } catch (ex) {
      setErr(ex.message || 'Failed to logout devices.')
    } finally {
      setBusyId(null)
    }
  }

  const toggleActive = async (u) => {
    setBusyId(u.id)
    setErr('')
    try {
      await api.patch(`/team/${u.id}`, { is_active: !u.is_active })
      onToast?.(`${u.email} ${u.is_active ? 'disabled & logged out' : 'enabled'}`)
      await loadUsers()
    } catch (ex) {
      setErr(ex.message || 'Could not change user status.')
    } finally {
      setBusyId(null)
    }
  }

  const removeUser = async (u) => {
    if (!window.confirm(`Delete user "${u.name}" (${u.email})?`)) return
    setBusyId(u.id)
    setErr('')
    try {
      await api.del(`/team/${u.id}`)
      onToast?.(`Deleted user ${u.email}`)
      await loadUsers()
    } catch (ex) {
      setErr(ex.message || 'Could not delete user.')
    } finally {
      setBusyId(null)
    }
  }

  const handleAddUser = async (e) => {
    e.preventDefault()
    setAdding(true)
    setErr('')
    try {
      await api.post('/team', {
        name: newName.trim(),
        email: newEmail.trim(),
        password: newPassword,
      })
      onToast?.(`User added: ${newEmail.trim().toLowerCase()}`)
      setNewName('')
      setNewEmail('')
      setNewPassword('')
      setAddOpen(false)
      await loadUsers()
    } catch (ex) {
      setErr(ex.message || 'Could not add user.')
    } finally {
      setAdding(false)
    }
  }

  return (
    <Modal title="User & Device Management (Admin)" onClose={onClose}>
      <div className="admin-users-wrap">
        <div className="admin-users-bar">
          <p className="muted small" style={{ margin: 0 }}>
            Admin stays permanent. Regular users allow <strong>1 active device</strong> at a time — signing in on another device automatically logs out the previous device.
          </p>
          <div className="admin-bar-actions">
            <button type="button" className="btn-soft small-btn" onClick={loadUsers} disabled={loading}>
              <IconRefresh size={14} /> Refresh
            </button>
            <button type="button" className="btn-primary small-btn" onClick={() => { setAddOpen((v) => !v); setErr('') }}>
              <IconPlus size={14} /> {addOpen ? 'Cancel' : 'Add User'}
            </button>
          </div>
        </div>

        {err && <div className="form-error" role="alert">{err}</div>}

        {addOpen && (
          <form className="admin-card add-card" onSubmit={handleAddUser}>
            <div className="admin-card-title">Create New User Login</div>
            <div className="admin-grid">
              <label className="field">
                <span>Name</span>
                <input value={newName} onChange={(e) => setNewName(e.target.value)} placeholder="e.g. Patel Staff" required />
              </label>
              <label className="field">
                <span>Login Email / ID</span>
                <input type="email" value={newEmail} onChange={(e) => setNewEmail(e.target.value)} placeholder="user@gmail.com" required />
              </label>
              <label className="field">
                <span>Password (min 8 chars)</span>
                <div className="pw-row">
                  <input
                    type={showNewPw ? 'text' : 'password'}
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    minLength={8}
                    placeholder="Enter password"
                    required
                  />
                  <button type="button" className="btn-soft small-btn" onClick={() => setShowNewPw((v) => !v)}>
                    {showNewPw ? 'Hide' : 'Show'}
                  </button>
                </div>
              </label>
            </div>
            <div className="admin-form-foot">
              <button type="submit" className="btn-primary small-btn" disabled={adding}>
                {adding ? 'Creating…' : 'Create User'}
              </button>
            </div>
          </form>
        )}

        <div className="admin-user-list">
          {loading && users.length === 0 ? (
            <p className="muted center pad">Loading users…</p>
          ) : users.map((u) => {
            const isPermAdmin = u.is_primary_admin || u.id === 1 || u.role === 'admin'
            const isEditing = editId === u.id
            const busy = busyId === u.id
            return (
              <div key={u.id} className={`admin-card ${!u.is_active ? 'inactive' : ''}`}>
                <div className="admin-user-top">
                  <div className="admin-user-meta">
                    <div className="admin-user-name-row">
                      <strong>{u.name}</strong>
                      <span className={`role-pill ${isPermAdmin ? 'admin' : 'agent'}`}>
                        {isPermAdmin ? 'Permanent Admin' : 'User · 1 Device'}
                      </span>
                      {!u.is_active ? (
                        <span className="status-pill off">Disabled</span>
                      ) : u.online_devices > 0 ? (
                        <span className="status-pill live">Online ({u.online_devices})</span>
                      ) : (
                        <span className="status-pill idle">Active</span>
                      )}
                    </div>
                    <div className="admin-user-email">{u.email}</div>
                  </div>

                  <div className="admin-user-btns">
                    <button
                      type="button"
                      className="btn-soft small-btn"
                      disabled={busy}
                      onClick={() => (isEditing ? setEditId(null) : startEdit(u))}
                    >
                      {isEditing ? 'Close' : 'Change ID / Password'}
                    </button>
                    <button
                      type="button"
                      className="btn-outline small-btn"
                      disabled={busy}
                      onClick={() => logoutUserDevices(u)}
                      title="Force logout all logged-in devices for this user"
                    >
                      <IconLogout size={14} /> Logout Devices
                    </button>
                    {!isPermAdmin && (
                      <>
                        <button
                          type="button"
                          className={`btn-outline small-btn ${u.is_active ? 'danger' : ''}`}
                          disabled={busy}
                          onClick={() => toggleActive(u)}
                        >
                          {u.is_active ? 'Disable' : 'Enable'}
                        </button>
                        <button
                          type="button"
                          className="icon-btn danger-icon"
                          style={{ width: 32, height: 32 }}
                          disabled={busy}
                          title="Delete user"
                          onClick={() => removeUser(u)}
                        >
                          <IconTrash size={16} />
                        </button>
                      </>
                    )}
                  </div>
                </div>

                {isEditing && (
                  <form className="admin-edit-form" onSubmit={(e) => saveEdit(e, u)}>
                    <div className="admin-grid">
                      <label className="field">
                        <span>Name</span>
                        <input value={editName} onChange={(e) => setEditName(e.target.value)} required />
                      </label>
                      <label className="field">
                        <span>Login Email / ID</span>
                        <input type="email" value={editEmail} onChange={(e) => setEditEmail(e.target.value)} required />
                      </label>
                      <label className="field">
                        <span>New Password (leave blank to keep same)</span>
                        <div className="pw-row">
                          <input
                            type={showEditPw ? 'text' : 'password'}
                            value={editPassword}
                            onChange={(e) => setEditPassword(e.target.value)}
                            minLength={8}
                            placeholder="New password (8+ chars)"
                          />
                          <button type="button" className="btn-soft small-btn" onClick={() => setShowEditPw((v) => !v)}>
                            {showEditPw ? 'Hide' : 'Show'}
                          </button>
                        </div>
                      </label>
                    </div>
                    <div className="admin-form-foot">
                      <span className="muted small">Changing Email or Password automatically logs out old devices.</span>
                      <div style={{ display: 'flex', gap: 8 }}>
                        <button type="button" className="btn-outline small-btn" onClick={() => setEditId(null)}>Cancel</button>
                        <button type="submit" className="btn-primary small-btn" disabled={busy}>
                          {busy ? 'Saving…' : 'Save Changes'}
                        </button>
                      </div>
                    </div>
                  </form>
                )}
              </div>
            )
          })}
        </div>
      </div>
    </Modal>
  )
}

const DEFAULT_COORDS = { lat: 26.9124, lng: 75.7873 } // Jaipur default before GPS/search

const PIN_ICON = L.divIcon({
  className: 'wa-map-pin-icon',
  html: `<svg width="36" height="44" viewBox="0 0 36 44" fill="none" xmlns="http://www.w3.org/2000/svg">
    <ellipse cx="18" cy="40" rx="7" ry="3" fill="rgba(0,0,0,0.22)"/>
    <path d="M18 2C9.716 2 3 8.716 3 17C3 27.5 18 40 18 40C18 40 33 27.5 33 17C33 8.716 26.284 2 18 2Z" fill="#EA4335" stroke="#FFFFFF" stroke-width="2.5"/>
    <circle cx="18" cy="16.5" r="5.5" fill="#FFFFFF"/>
  </svg>`,
  iconSize: [36, 44],
  iconAnchor: [18, 40],
})

export function LocationModal({ contactName, onClose, onResolve, onSearch, onReverse, onSend }) {
  const mapElRef = useRef(null)
  const mapRef = useRef(null)
  const markerRef = useRef(null)
  const reverseSeqRef = useRef(0)

  const [query, setQuery] = useState('')
  const [results, setResults] = useState([])
  const [searching, setSearching] = useState(false)
  const [selected, setSelected] = useState({
    lat: DEFAULT_COORDS.lat,
    lng: DEFAULT_COORDS.lng,
    name: 'Jaipur',
    address: 'Tap on map or search a place',
  })
  const [gps, setGps] = useState(null) // { lat, lng, accuracy, name, address }
  const [locating, setLocating] = useState(false)
  const [reversing, setReversing] = useState(false)
  const [sending, setSending] = useState(false)
  const [err, setErr] = useState('')

  const reversePin = async (lat, lng, presetName) => {
    const seq = ++reverseSeqRef.current
    setReversing(true)
    try {
      const r = await onReverse?.(lat, lng)
      if (seq !== reverseSeqRef.current) return
      if (r?.data) {
        setSelected({
          lat,
          lng,
          name: presetName || r.data.name || 'Selected location',
          address: r.data.address || `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
        })
      }
    } catch {
      if (seq !== reverseSeqRef.current) return
      setSelected((cur) => ({
        ...cur,
        lat,
        lng,
        name: presetName || cur.name || 'Dropped pin',
        address: `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
      }))
    } finally {
      if (seq === reverseSeqRef.current) setReversing(false)
    }
  }

  const moveMapTo = (lat, lng, zoom = 16, skipReverse = false, preset = null) => {
    const map = mapRef.current
    const marker = markerRef.current
    if (marker) marker.setLatLng([lat, lng])
    if (map) map.setView([lat, lng], zoom, { animate: true })
    if (preset) {
      setSelected({ lat, lng, name: preset.name, address: preset.address })
    } else {
      setSelected((cur) => ({ ...cur, lat, lng }))
    }
    if (!skipReverse) reversePin(lat, lng, preset?.name)
  }

  // Initialize interactive Leaflet map once
  useEffect(() => {
    if (!mapElRef.current || mapRef.current) return
    const map = L.map(mapElRef.current, {
      center: [DEFAULT_COORDS.lat, DEFAULT_COORDS.lng],
      zoom: 13,
      zoomControl: true,
    })
    L.tileLayer('https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png', {
      subdomains: 'abcd',
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap &copy; CARTO',
    }).addTo(map)

    const marker = L.marker([DEFAULT_COORDS.lat, DEFAULT_COORDS.lng], {
      draggable: true,
      icon: PIN_ICON,
    }).addTo(map)

    marker.on('dragend', () => {
      const pos = marker.getLatLng()
      setErr('')
      setResults([])
      setSelected((cur) => ({ ...cur, lat: pos.lat, lng: pos.lng }))
      reversePin(pos.lat, pos.lng)
    })

    map.on('click', (e) => {
      const { lat, lng } = e.latlng
      setErr('')
      setResults([])
      marker.setLatLng([lat, lng])
      setSelected((cur) => ({ ...cur, lat, lng }))
      reversePin(lat, lng)
    })

    mapRef.current = map
    markerRef.current = marker
    setTimeout(() => map.invalidateSize(), 120)

    // Try auto-locating current GPS quietly on open (just like WhatsApp)
    if (navigator.geolocation) {
      setLocating(true)
      navigator.geolocation.getCurrentPosition(
        async (pos) => {
          const lat = pos.coords.latitude
          const lng = pos.coords.longitude
          const accuracy = Math.round(pos.coords.accuracy || 0)
          setLocating(false)
          moveMapTo(lat, lng, 16, true)
          let rev = null
          try { rev = (await onReverse?.(lat, lng))?.data } catch {}
          const info = {
            lat,
            lng,
            accuracy,
            name: rev?.name || 'Current location',
            address: rev?.address || `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
          }
          setGps(info)
          setSelected({ lat, lng, name: info.name, address: info.address })
        },
        () => {
          setLocating(false)
        },
        { enableHighAccuracy: true, timeout: 8000 },
      )
    }

    return () => {
      map.remove()
      mapRef.current = null
      markerRef.current = null
    }
  }, [])

  // Debounced live place search
  useEffect(() => {
    const q = query.trim()
    if (q.length < 2) {
      setResults([])
      return
    }
    if (/https?:\/\/|maps\.app\.goo\.gl|goo\.gl\/maps/i.test(q)) {
      return
    }
    let cancelled = false
    const t = setTimeout(async () => {
      setSearching(true)
      try {
        const r = await onSearch?.(q, selected.lat, selected.lng)
        if (!cancelled) setResults(r?.data || [])
      } catch {
        if (!cancelled) setResults([])
      } finally {
        if (!cancelled) setSearching(false)
      }
    }, 350)
    return () => { cancelled = true; clearTimeout(t) }
  }, [query])

  const handleLinkOrSearchEnter = async (rawText) => {
    const val = (rawText ?? query).trim()
    if (!val) return
    setErr('')
    if (/https?:\/\/|^-?\d+\.\d+\s*,\s*-?\d+\.\d+$/i.test(val)) {
      setSearching(true)
      try {
        const r = await onResolve?.(val)
        if (r?.data) {
          setResults([])
          moveMapTo(r.data.latitude, r.data.longitude, 16, false, r.data.name ? { name: r.data.name, address: '' } : null)
        }
      } catch (e) {
        setErr(e.message || 'Could not read that Maps link.')
      } finally {
        setSearching(false)
      }
      return
    }
    if (results.length > 0) {
      const first = results[0]
      setResults([])
      setQuery(first.name)
      moveMapTo(first.latitude, first.longitude, 16, true, { name: first.name, address: first.address })
    }
  }

  const locateMe = (autoSend = false) => {
    setErr('')
    if (!navigator.geolocation) {
      setErr('Location is not supported in this browser. Search a place or tap on the map.')
      return
    }
    setLocating(true)
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        const lat = pos.coords.latitude
        const lng = pos.coords.longitude
        const accuracy = Math.round(pos.coords.accuracy || 0)
        setLocating(false)
        moveMapTo(lat, lng, 16, true)
        let rev = null
        try { rev = (await onReverse?.(lat, lng))?.data } catch {}
        const info = {
          lat,
          lng,
          accuracy,
          name: rev?.name || 'Current location',
          address: rev?.address || `${lat.toFixed(5)}, ${lng.toFixed(5)}`,
        }
        setGps(info)
        setSelected({ lat, lng, name: info.name, address: info.address })
        if (autoSend) sendLoc(info)
      },
      (e) => {
        setLocating(false)
        setErr(e.message || 'Allow location permission in browser, or search/click on the map.')
      },
      { enableHighAccuracy: true, timeout: 10000 },
    )
  }

  const sendLoc = async (loc) => {
    if (sending || !loc) return
    setSending(true)
    setErr('')
    try {
      const ok = await onSend({
        latitude: loc.lat,
        longitude: loc.lng,
        name: loc.name || undefined,
        address: loc.address || undefined,
      })
      if (ok) onClose()
    } finally {
      setSending(false)
    }
  }

  return (
    <Modal title={`Send location to ${contactName}`} onClose={onClose}>
      <div className="wa-loc-picker">
        <div className="wa-loc-search-wrap">
          <div className="search wa-loc-search">
            <IconSearch size={18} />
            <input
              aria-label="Search location"
              placeholder="Search place, area, landmark, or paste Google Maps link…"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              onPaste={(e) => {
                const pasted = e.clipboardData?.getData('text') || ''
                if (/https?:\/\/|^-?\d+\.\d+\s*,\s*-?\d+\.\d+$/i.test(pasted.trim())) {
                  setTimeout(() => handleLinkOrSearchEnter(pasted), 30)
                }
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault()
                  handleLinkOrSearchEnter()
                }
              }}
            />
            {query && (
              <button type="button" className="icon-btn" style={{ width: 28, height: 28 }} onClick={() => { setQuery(''); setResults([]) }}>
                <IconX size={15} />
              </button>
            )}
          </div>
          {searching && <div className="wa-loc-hint">Searching places…</div>}
          {results.length > 0 && (
            <div className="wa-loc-results">
              {results.map((item, idx) => (
                <button
                  key={`${item.latitude}-${item.longitude}-${idx}`}
                  type="button"
                  className="wa-loc-result-item"
                  onClick={() => {
                    setResults([])
                    setQuery(item.name)
                    moveMapTo(item.latitude, item.longitude, 16, true, { name: item.name, address: item.address })
                  }}
                >
                  <span className="wa-loc-result-icon"><IconPin size={16} /></span>
                  <span className="wa-loc-result-text">
                    <strong>{item.name}</strong>
                    <small>{item.address}</small>
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>

        <div className="wa-map-box">
          <div ref={mapElRef} className="wa-leaflet-map" />
          <button
            type="button"
            className="wa-map-gps-btn"
            title="My current location"
            aria-label="My current location"
            disabled={locating}
            onClick={() => locateMe(false)}
          >
            <IconLocate size={20} />
          </button>
          <div className="wa-map-tip">Tap anywhere or drag the pin to adjust</div>
        </div>

        {err && <div className="form-error">{err}</div>}

        <div className="wa-loc-actions">
          <button
            type="button"
            className="wa-loc-action-row"
            disabled={sending || locating}
            onClick={() => (gps ? sendLoc(gps) : locateMe(true))}
          >
            <span className="wa-loc-circle current"><IconLocate size={20} /></span>
            <span className="wa-loc-action-body">
              <strong>Send your current location</strong>
              <small>
                {locating ? 'Detecting GPS…' : gps ? `Accurate to ${gps.accuracy || 15} m · ${gps.name}` : 'Use device GPS and send immediately'}
              </small>
            </span>
            <span className="wa-loc-send-chip"><IconSend size={15} /></span>
          </button>

          <button
            type="button"
            className="wa-loc-action-row primary"
            disabled={sending}
            onClick={() => sendLoc(selected)}
          >
            <span className="wa-loc-circle pin"><IconPin size={20} /></span>
            <span className="wa-loc-action-body">
              <strong>{reversing ? 'Finding address…' : selected.name || 'Send this location'}</strong>
              <small>{selected.address}</small>
            </span>
            <span className="btn-primary wa-loc-send-btn">{sending ? 'Sending…' : 'Send'}</span>
          </button>
        </div>
      </div>
    </Modal>
  )
}
