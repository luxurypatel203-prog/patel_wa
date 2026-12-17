import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { IconAttach, IconClock, IconDownload, IconNote, IconPhone, IconPin, IconSend, IconTemplate, IconX, Ticks } from './icons.jsx'
import { avatarColors, clockTime, dayLabel, fileSize, initials, windowLeft } from './utils.js'

export default function ChatView({ conversation, messages, hasMoreMessages, team, quickReplies, onSend, onLoadOlder, onUpdate, onOpenTemplates, onStartCall, onRequestCallPermission, callBusy }) {
  const c = conversation
  const [text, setText] = useState('')
  const [noteMode, setNoteMode] = useState(false)
  const [files, setFiles] = useState([])
  const [sending, setSending] = useState(false)
  const [loadingOlderUi, setLoadingOlderUi] = useState(false)
  const [, tick] = useState(0)
  const scrollRef = useRef(null)
  const fileRef = useRef(null)
  const stickToBottom = useRef(true)
  const loadingOlder = useRef(false)

  // refresh the window countdown every minute
  useEffect(() => {
    const t = setInterval(() => tick((x) => x + 1), 60000)
    return () => clearInterval(t)
  }, [])

  useLayoutEffect(() => {
    const el = scrollRef.current
    if (el && stickToBottom.current) el.scrollTop = el.scrollHeight
  }, [messages.length])

  const triggerLoadOlder = async () => {
    if (!hasMoreMessages || loadingOlder.current) return
    const el = scrollRef.current
    loadingOlder.current = true
    setLoadingOlderUi(true)
    stickToBottom.current = false
    const beforeHeight = el ? el.scrollHeight : 0
    try {
      const more = await onLoadOlder()
      if (more && el) {
        requestAnimationFrame(() => {
          el.scrollTop = el.scrollHeight - beforeHeight
        })
      }
    } finally {
      loadingOlder.current = false
      setLoadingOlderUi(false)
    }
  }

  const onScroll = async (e) => {
    const el = e.currentTarget
    stickToBottom.current = el.scrollHeight - el.scrollTop - el.clientHeight < 80
    if (el.scrollTop < 40 && hasMoreMessages && !loadingOlder.current) {
      await triggerLoadOlder()
    }
  }

  const left = windowLeft(c.window_expires_at)
  const canFreeForm = c.window_open && !!left

  const submit = async (e) => {
    e?.preventDefault()
    if (sending) return
    if (noteMode) {
      if (!text.trim()) return
      setSending(true)
      stickToBottom.current = true
      const ok = await onSend({ note: text.trim() })
      setSending(false)
      if (ok) setText('')
      return
    }
    if (files.length > 0) {
      setSending(true)
      stickToBottom.current = true
      const caption = text.trim()
      const remaining = [...files]
      for (let i = 0; i < files.length; i++) {
        const fd = new FormData()
        fd.append('file', files[i])
        if (i === 0 && caption) fd.append('caption', caption)
        const ok = await onSend(fd)
        if (ok) remaining.shift()
        else break
      }
      setFiles(remaining)
      if (remaining.length === 0) setText('')
      setSending(false)
      return
    }
    if (!text.trim()) return
    setSending(true)
    stickToBottom.current = true
    const ok = await onSend({ text: text.trim() })
    setSending(false)
    if (ok) setText('')
  }

  const [avBg, avFg] = avatarColors(c.contact.id)
  let lastDay = ''

  return (
    <main className="chat">
      <header className="chat-head">
        <div className="avatar" style={{ background: avBg, color: avFg, width: 44, height: 44 }}>{initials(c.contact.display_name)}</div>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div className="chat-title">{c.contact.display_name}</div>
          <div className="muted small">{c.contact.phone}</div>
        </div>
        {left ? (
          <div className="window-badge"><IconClock size={16} />Reply window: {left} left</div>
        ) : (
          <div className="window-badge closed"><IconClock size={16} />Window closed · template only</div>
        )}
        <button
          className="btn-call"
          disabled={callBusy}
          onClick={() => onStartCall?.(c)}
          title="Call customer on WhatsApp (requires customer call permission)"
        >
          <IconPhone size={16} /> Call
        </button>
        {canFreeForm && (
          <button
            className="btn-soft"
            onClick={() => onRequestCallPermission?.(c)}
            title="Send WhatsApp Call Permission Request to customer"
          >
            Ask call permission
          </button>
        )}
        <label className="select-wrap">
          <span className="sr-only">Assigned to</span>
          <select value={c.assignee?.id || ''} onChange={(e) => onUpdate({ assigned_user_id: e.target.value ? Number(e.target.value) : null })}>
            <option value="">Unassigned</option>
            {team.map((t) => <option key={t.id} value={t.id}>Assigned: {t.name}</option>)}
          </select>
        </label>
        {c.status === 'resolved' ? (
          <button className="btn-soft" onClick={() => onUpdate({ status: 'open' })}>Reopen</button>
        ) : (
          <button className="btn-soft" onClick={() => onUpdate({ status: 'resolved' })}>Mark resolved</button>
        )}
      </header>

      <div className="messages" ref={scrollRef} onScroll={onScroll}>
        {hasMoreMessages && (
          <div className="load-more-wrap">
            <button type="button" className="btn-soft" disabled={loadingOlderUi} onClick={triggerLoadOlder}>
              {loadingOlderUi ? 'Loading older messages…' : 'Load older messages'}
            </button>
          </div>
        )}
        {messages.map((m) => {
          const day = dayLabel(m.created_at)
          const showDay = day !== lastDay
          lastDay = day
          return (
            <div key={m.id} className="msg-wrap">
              {showDay && <div className="day-pill">{day}</div>}
              <Bubble m={m} />
            </div>
          )
        })}
      </div>

      <footer className="composer">
        {quickReplies.length > 0 && canFreeForm && !noteMode && (
          <div className="quick-row">
            {quickReplies.map((q) => (
              <button key={q.id} className="quick" onClick={() => setText(q.body)}>Quick reply: {q.title}</button>
            ))}
          </div>
        )}
        {files.length > 0 && (
          <div className="file-chips">
            {files.map((f, idx) => (
              <div key={`${f.name}-${f.size}-${idx}`} className="file-chip">
                <IconAttach size={15} />
                <span className="file-chip-name">{f.name}</span>
                <span className="muted small">· {fileSize(f.size)}</span>
                <button type="button" className="icon-btn" aria-label="Remove file" disabled={sending} onClick={() => setFiles((prev) => prev.filter((_, i) => i !== idx))}><IconX size={15} /></button>
              </div>
            ))}
            {files.length > 1 && (
              <button type="button" className="btn-soft small-btn" disabled={sending} onClick={() => setFiles([])}>Clear ({files.length})</button>
            )}
          </div>
        )}
        {!canFreeForm && !noteMode ? (
          <div className="window-closed-bar">
            <span>24 hours have passed since the customer's last message. Only approved templates can be sent now.</span>
            <button className="btn-primary" onClick={onOpenTemplates}>Send template</button>
            <button className="btn-soft" onClick={() => setNoteMode(true)}>Add internal note</button>
          </div>
        ) : (
          <form className="composer-row" onSubmit={submit}>
            <input ref={fileRef} type="file" multiple hidden onChange={(e) => { const picked = Array.from(e.target.files || []); if (picked.length) setFiles((prev) => [...prev, ...picked]); e.target.value = '' }} />
            <button type="button" className="icon-btn round" aria-label="Attach files" title="Attach photos or files (multiple allowed)" disabled={noteMode || sending} onClick={() => fileRef.current.click()}><IconAttach size={22} /></button>
            <button type="button" className="btn-white" onClick={onOpenTemplates}><IconTemplate size={18} />Template</button>
            <button type="button" className={`btn-white ${noteMode ? 'note-on' : ''}`} onClick={() => setNoteMode((v) => !v)} title="Internal note (not sent to customer)"><IconNote size={18} />Note</button>
            <label className={`composer-input ${noteMode ? 'note' : ''}`}>
              <textarea
                aria-label="Type a message"
                rows={1}
                placeholder={noteMode ? 'Internal note — only your team sees this' : files.length ? `Add a caption for ${files.length} file${files.length > 1 ? 's' : ''} (optional)` : 'Type a message'}
                value={text}
                onChange={(e) => setText(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) submit(e) }}
              />
            </label>
            <button className="send-btn" aria-label="Send" disabled={sending}><IconSend size={20} /></button>
          </form>
        )}
      </footer>
    </main>
  )
}

function Bubble({ m }) {
  if (m.direction === 'note') {
    return <div className="note-pill">Internal note by {m.user?.name || 'staff'}: {m.body}</div>
  }
  const out = m.direction === 'out'
  return (
    <div className={`bubble ${out ? 'out' : 'in'} ${m.type === 'image' || m.type === 'video' ? 'media' : ''}`}>
      {out && m.user && <div className="bubble-author">{m.user.name}</div>}
      {m.type === 'template' && <div className="bubble-tag">Template</div>}
      <Content m={m} />
      <div className="bubble-time">
        {clockTime(m.created_at)}
        {out && <Ticks status={m.status} />}
      </div>
      {m.status === 'failed' && <div className="bubble-error">{m.error || 'Not delivered'}</div>}
    </div>
  )
}

function Content({ m }) {
  if (m.media_pending) return <div className="muted small">Downloading {m.type}…</div>
  switch (m.type) {
    case 'image':
    case 'sticker':
      return (
        <>
          {m.media_url && <a href={m.media_url} target="_blank" rel="noreferrer"><img className="bubble-img" src={m.media_url} alt={m.body || 'Photo'} /></a>}
          {m.body && <div className="bubble-text">{m.body}</div>}
        </>
      )
    case 'video':
      return (
        <>
          {m.media_url && <video className="bubble-img" src={m.media_url} controls preload="metadata" />}
          {m.body && <div className="bubble-text">{m.body}</div>}
        </>
      )
    case 'audio':
      return m.media_url ? <audio src={m.media_url} controls preload="none" style={{ width: 280 }} /> : <div className="muted small">Voice message</div>
    case 'document':
      return (
        <div className="doc">
          <div className="doc-icon">{(m.file_name?.split('.').pop() || 'FILE').slice(0, 4).toUpperCase()}</div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="doc-name">{m.file_name || 'Document'}</div>
            <div className="muted small">{fileSize(m.file_size)}</div>
          </div>
          {m.media_url && <a className="icon-btn round bordered" href={m.media_url} aria-label="Download" target="_blank" rel="noreferrer"><IconDownload size={18} /></a>}
          {m.body && <div className="bubble-text" style={{ width: '100%' }}>{m.body}</div>}
        </div>
      )
    case 'location': {
      const loc = m.location
      const href = loc ? `https://maps.google.com/?q=${loc.latitude},${loc.longitude}` : null
      return <a className="loc" href={href || undefined} target="_blank" rel="noreferrer"><IconPin size={18} /> {m.body || 'Shared location'}</a>
    }
    case 'reaction':
      return <div className="bubble-text">Reacted {m.body}</div>
    case 'call':
      return <div className="bubble-call"><IconPhone size={16} /> <span>{m.body || 'Voice call'}</span></div>
    case 'call_permission':
      return <div className="bubble-call"><IconPhone size={16} /> <span>{m.body || 'Call permission request'}</span></div>
    default:
      return <div className="bubble-text">{m.body}</div>
  }
}
