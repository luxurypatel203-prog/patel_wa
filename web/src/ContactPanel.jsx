import { useEffect, useState } from 'react'
import { avatarColors, initials, labelColors, listTime, LABEL_OPTIONS } from './utils.js'
import { IconX } from './icons.jsx'

export default function ContactPanel({ conversation, messages, onUpdateContact, onAddNote, onOpenTemplates }) {
  const ct = conversation.contact
  const [name, setName] = useState(ct.name || '')
  const [note, setNote] = useState('')
  const [addingLabel, setAddingLabel] = useState(false)
  useEffect(() => setName(ct.name || ''), [ct.id, ct.name])

  const [bg, fg] = avatarColors(ct.id)
  const labels = ct.labels || []
  const media = messages.filter((m) => m.media_url && ['image', 'video', 'document', 'audio'].includes(m.type)).slice(-6)

  const saveName = () => { if (name.trim() !== (ct.name || '')) onUpdateContact({ name: name.trim() || null }) }

  return (
    <aside className="panel" aria-label="Contact details">
      <div className="panel-head">Contact info</div>
      <div className="panel-section center">
        <div className="avatar big" style={{ background: bg, color: fg }}>{initials(ct.display_name)}</div>
        <input className="name-input" aria-label="Contact name" value={name} placeholder={ct.profile_name || 'Add name'} onChange={(e) => setName(e.target.value)} onBlur={saveName} onKeyDown={(e) => e.key === 'Enter' && e.currentTarget.blur()} />
        <div className="muted">{ct.phone}</div>
        {ct.profile_name && ct.name && <div className="muted small">WhatsApp name: {ct.profile_name}</div>}
        <div className="labels">
          {labels.map((l) => {
            const [lb, lf] = labelColors(l)
            return (
              <span key={l} className="tag big" style={{ background: lb, color: lf }}>
                {l}
                <button className="tag-x" aria-label={`Remove ${l}`} onClick={() => onUpdateContact({ labels: labels.filter((x) => x !== l) })}><IconX size={12} /></button>
              </span>
            )
          })}
          {addingLabel ? (
            <select autoFocus aria-label="Add label" onBlur={() => setAddingLabel(false)} onChange={(e) => { if (e.target.value) onUpdateContact({ labels: [...labels, e.target.value] }); setAddingLabel(false) }} defaultValue="">
              <option value="">Choose…</option>
              {LABEL_OPTIONS.filter((l) => !labels.includes(l)).map((l) => <option key={l}>{l}</option>)}
            </select>
          ) : (
            <button className="tag big add" onClick={() => setAddingLabel(true)}>+ Label</button>
          )}
        </div>
      </div>

      <div className="panel-section">
        <Info label="Assigned to" value={conversation.assignee?.name || 'Unassigned'} />
        <Info label="Source" value={ct.source || 'WhatsApp'} />
        <Info label="Customer since" value={ct.created_at ? new Date(ct.created_at).toLocaleDateString() : '—'} />
        <Info label="Status" value={conversation.status === 'resolved' ? 'Resolved' : 'Open'} />
      </div>

      <div className="panel-section">
        <div className="section-title">Notes</div>
        {(ct.notes || []).map((n) => (
          <div key={n.id} className="note-card">
            {n.body}
            <div className="muted small" style={{ marginTop: 4 }}>{n.user} · {listTime(n.created_at)}</div>
          </div>
        ))}
        <form onSubmit={(e) => { e.preventDefault(); if (note.trim()) { onAddNote(note.trim()); setNote('') } }} className="note-form">
          <input aria-label="New note" placeholder="Add a note about this customer" value={note} onChange={(e) => setNote(e.target.value)} />
          <button className="link-btn">Add</button>
        </form>
      </div>

      {media.length > 0 && (
        <div className="panel-section">
          <div className="section-title">Shared media</div>
          <div className="media-grid">
            {media.map((m) => (
              <a key={m.id} href={m.media_url} target="_blank" rel="noreferrer" className="media-tile">
                {m.type === 'image' ? <img src={m.media_url} alt="" /> : <span>{m.type === 'document' ? (m.file_name?.split('.').pop() || 'DOC').toUpperCase() : m.type.toUpperCase()}</span>}
              </a>
            ))}
          </div>
        </div>
      )}

      <div style={{ flex: 1 }} />
      <div className="panel-actions">
        <button className="btn-outline danger" onClick={() => onUpdateContact({ blocked: !ct.blocked })}>{ct.blocked ? 'Unblock' : 'Block'}</button>
        <button className="btn-primary" onClick={onOpenTemplates}>Send template</button>
      </div>
    </aside>
  )
}

function Info({ label, value }) {
  return (
    <div className="info">
      <div className="info-label">{label}</div>
      <div>{value}</div>
    </div>
  )
}
