import { useState } from 'react'
import { IconRefresh, IconX } from './icons.jsx'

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
