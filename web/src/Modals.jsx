import { useState } from 'react'
import { IconLocate, IconPin, IconRefresh, IconX } from './icons.jsx'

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

export function LocationModal({ contactName, onClose, onResolve, onSend }) {
  const [mapInput, setMapInput] = useState('')
  const [latitude, setLatitude] = useState('')
  const [longitude, setLongitude] = useState('')
  const [name, setName] = useState('')
  const [address, setAddress] = useState('')
  const [busy, setBusy] = useState(false)
  const [resolving, setResolving] = useState(false)
  const [locating, setLocating] = useState(false)
  const [err, setErr] = useState('')

  const latNum = Number(latitude)
  const lngNum = Number(longitude)
  const hasCoords = latitude !== '' && longitude !== '' && Number.isFinite(latNum) && Number.isFinite(lngNum) && Math.abs(latNum) <= 90 && Math.abs(lngNum) <= 180

  const useMyLocation = () => {
    setErr('')
    if (!navigator.geolocation) {
      setErr('Geolocation is not supported in this browser.')
      return
    }
    setLocating(true)
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLatitude(pos.coords.latitude.toFixed(6))
        setLongitude(pos.coords.longitude.toFixed(6))
        setLocating(false)
      },
      (e) => {
        setErr(e.message || 'Could not get current location. Allow location permission or paste a Google Maps link.')
        setLocating(false)
      },
      { enableHighAccuracy: true, timeout: 12000 },
    )
  }

  const extractLink = async (rawVal) => {
    const val = (rawVal ?? mapInput).trim()
    if (!val) return
    setErr('')
    setResolving(true)
    try {
      const r = await onResolve(val)
      if (r?.data) {
        setLatitude(String(r.data.latitude))
        setLongitude(String(r.data.longitude))
        if (r.data.name && !name) setName(r.data.name)
      }
    } catch (e) {
      setErr(e.message || 'Could not read coordinates from link.')
    } finally {
      setResolving(false)
    }
  }

  const submit = async (e) => {
    e.preventDefault()
    if (!hasCoords || busy) return
    setBusy(true)
    setErr('')
    try {
      const ok = await onSend({
        latitude: latNum,
        longitude: lngNum,
        name: name.trim() || undefined,
        address: address.trim() || undefined,
      })
      if (ok) onClose()
    } finally {
      setBusy(false)
    }
  }

  return (
    <Modal title={`Send location to ${contactName}`} onClose={onClose}>
      <form className="stack" onSubmit={submit}>
        <div className="loc-actions-row">
          <button type="button" className="btn-soft" disabled={locating} onClick={useMyLocation} style={{ display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <IconLocate size={16} /> {locating ? 'Getting GPS…' : 'Use my current location'}
          </button>
        </div>

        <label className="field">
          <span>Paste Google Maps link or coordinates</span>
          <div className="note-form">
            <input
              value={mapInput}
              onChange={(e) => setMapInput(e.target.value)}
              onPaste={(e) => {
                const pasted = e.clipboardData?.getData('text') || ''
                if (/maps|goo\.gl|^-?\d+\.\d+\s*,\s*-?\d+\.\d+$/i.test(pasted.trim())) {
                  setTimeout(() => extractLink(pasted), 50)
                }
              }}
              placeholder="https://maps.app.goo.gl/... or 26.9124, 75.7873"
            />
            <button type="button" className="btn-soft" disabled={resolving || !mapInput.trim()} onClick={() => extractLink()}>
              {resolving ? 'Reading…' : 'Extract'}
            </button>
          </div>
        </label>

        <div className="loc-coords-grid">
          <label className="field">
            <span>Latitude</span>
            <input value={latitude} onChange={(e) => setLatitude(e.target.value)} placeholder="26.912400" required />
          </label>
          <label className="field">
            <span>Longitude</span>
            <input value={longitude} onChange={(e) => setLongitude(e.target.value)} placeholder="75.787300" required />
          </label>
        </div>

        <label className="field">
          <span>Place name (optional)</span>
          <input value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Patel Logistics Office" />
        </label>

        <label className="field">
          <span>Address (optional)</span>
          <input value={address} onChange={(e) => setAddress(e.target.value)} placeholder="Street, landmark, city" />
        </label>

        {hasCoords && (
          <div className="loc-preview">
            <iframe
              title="Location preview"
              className="loc-modal-map"
              src={`https://www.openstreetmap.org/export/embed.html?bbox=${lngNum - 0.008},${latNum - 0.006},${lngNum + 0.008},${latNum + 0.006}&layer=mapnik&marker=${latNum},${lngNum}`}
            />
            <a href={`https://maps.google.com/?q=${latNum},${lngNum}`} target="_blank" rel="noreferrer" className="link-btn small">
              <IconPin size={14} /> Preview on Google Maps ({latNum.toFixed(5)}, {lngNum.toFixed(5)})
            </a>
          </div>
        )}

        {err && <div className="form-error">{err}</div>}

        <button className="btn-primary" disabled={!hasCoords || busy}>
          {busy ? 'Sending location…' : 'Send location'}
        </button>
      </form>
    </Modal>
  )
}
