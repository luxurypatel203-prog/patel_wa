import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { IconAttach, IconClock, IconDownload, IconMic, IconNote, IconPhone, IconPin, IconReply, IconSend, IconTemplate, IconTrash, IconX, Ticks } from './icons.jsx'
import { LocationModal } from './Modals.jsx'
import { avatarColors, clockTime, dayLabel, fileSize, initials, windowLeft } from './utils.js'

function quotedSummary(q) {
  if (!q) return ''
  switch (q.type) {
    case 'image': return q.body ? `Photo: ${q.body}` : 'Photo'
    case 'video': return q.body ? `Video: ${q.body}` : 'Video'
    case 'audio': return 'Voice message'
    case 'document': return q.file_name || 'Document'
    case 'sticker': return 'Sticker'
    case 'location': return q.body ? `Location: ${q.body}` : 'Location'
    case 'template': return q.body || 'Template'
    default: return q.body || q.type || ''
  }
}

function formatTimer(sec) {
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return `${m}:${String(s).padStart(2, '0')}`
}

export default function ChatView({ conversation, messages, hasMoreMessages, team, quickReplies, onSend, onResolveLocation, onError, onLoadOlder, onUpdate, onOpenTemplates, onStartCall, onRequestCallPermission, callBusy }) {
  const c = conversation
  const [text, setText] = useState('')
  const [noteMode, setNoteMode] = useState(false)
  const [files, setFiles] = useState([])
  const [replyTo, setReplyTo] = useState(null)
  const [showLocation, setShowLocation] = useState(false)
  const [highlightId, setHighlightId] = useState(null)
  const [recording, setRecording] = useState(false)
  const [recSeconds, setRecSeconds] = useState(0)
  const [sending, setSending] = useState(false)
  const [loadingOlderUi, setLoadingOlderUi] = useState(false)
  const [, tick] = useState(0)
  const scrollRef = useRef(null)
  const fileRef = useRef(null)
  const inputRef = useRef(null)
  const msgRefs = useRef({})
  const stickToBottom = useRef(true)
  const loadingOlder = useRef(false)
  const mediaRecorderRef = useRef(null)
  const mediaStreamRef = useRef(null)
  const recChunksRef = useRef([])
  const recTimerRef = useRef(null)
  const recActionRef = useRef('cancel')
  const replyToRef = useRef(null)
  replyToRef.current = replyTo

  // refresh the window countdown every minute
  useEffect(() => {
    const t = setInterval(() => tick((x) => x + 1), 60000)
    return () => clearInterval(t)
  }, [])

  // clean up active voice recording if switching chats or unmounting
  useEffect(() => () => {
    recActionRef.current = 'cancel'
    clearInterval(recTimerRef.current)
    try { mediaRecorderRef.current?.stop() } catch {}
    mediaStreamRef.current?.getTracks().forEach((tr) => tr.stop())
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

  const jumpToMessage = (targetId) => {
    const el = msgRefs.current[targetId]
    if (!el) return
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    setHighlightId(targetId)
    setTimeout(() => setHighlightId((cur) => (cur === targetId ? null : cur)), 1800)
  }

  const pickReply = (m) => {
    setNoteMode(false)
    setReplyTo(m)
    requestAnimationFrame(() => inputRef.current?.focus())
  }

  const left = windowLeft(c.window_expires_at)
  const canFreeForm = c.window_open && !!left

  const startRecording = async () => {
    if (recording || sending || !canFreeForm) return
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      onError?.('Voice recording is not supported in this browser.')
      return
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      const candidates = ['audio/ogg;codecs=opus', 'audio/webm;codecs=opus', 'audio/mp4', 'audio/webm']
      const mimeType = candidates.find((m) => MediaRecorder.isTypeSupported(m)) || ''
      const mr = mimeType ? new MediaRecorder(stream, { mimeType }) : new MediaRecorder(stream)
      recChunksRef.current = []
      mediaStreamRef.current = stream
      mediaRecorderRef.current = mr
      recActionRef.current = 'cancel'

      mr.ondataavailable = (ev) => {
        if (ev.data && ev.data.size > 0) recChunksRef.current.push(ev.data)
      }
      mr.onstop = async () => {
        clearInterval(recTimerRef.current)
        stream.getTracks().forEach((tr) => tr.stop())
        mediaStreamRef.current = null
        mediaRecorderRef.current = null
        const action = recActionRef.current
        const chunks = recChunksRef.current
        recChunksRef.current = []
        setRecording(false)
        setRecSeconds(0)
        if (action !== 'send' || !chunks.length) return

        const actualMime = (mr.mimeType || mimeType || 'audio/webm').split(';')[0]
        const ext = actualMime.includes('ogg') ? 'ogg' : actualMime.includes('mp4') ? 'm4a' : 'webm'
        const blob = new Blob(chunks, { type: actualMime })
        if (blob.size < 256) return
        const fd = new FormData()
        fd.append('file', blob, `voice-note.${ext}`)
        fd.append('voice', '1')
        if (replyToRef.current?.wa_message_id) fd.append('reply_to', replyToRef.current.wa_message_id)
        setSending(true)
        stickToBottom.current = true
        const ok = await onSend(fd)
        setSending(false)
        if (ok) setReplyTo(null)
      }

      mr.start(250)
      setRecording(true)
      setRecSeconds(0)
      recTimerRef.current = setInterval(() => setRecSeconds((s) => s + 1), 1000)
    } catch (e) {
      onError?.(e?.message || 'Microphone permission denied.')
    }
  }

  const finishRecording = (action) => {
    recActionRef.current = action
    clearInterval(recTimerRef.current)
    const mr = mediaRecorderRef.current
    if (mr && mr.state !== 'inactive') {
      mr.stop()
    } else {
      mediaStreamRef.current?.getTracks().forEach((tr) => tr.stop())
      setRecording(false)
      setRecSeconds(0)
    }
  }

  const submit = async (e) => {
    e?.preventDefault()
    if (sending) return
    const replyWaId = replyTo?.wa_message_id || null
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
        if (i === 0 && replyWaId) fd.append('reply_to', replyWaId)
        const ok = await onSend(fd)
        if (ok) remaining.shift()
        else break
      }
      setFiles(remaining)
      if (remaining.length === 0) {
        setText('')
        setReplyTo(null)
      }
      setSending(false)
      return
    }
    if (!text.trim()) return
    setSending(true)
    stickToBottom.current = true
    const ok = await onSend({ text: text.trim(), ...(replyWaId ? { reply_to: replyWaId } : {}) })
    setSending(false)
    if (ok) {
      setText('')
      setReplyTo(null)
    }
  }

  const sendLocation = async (loc) => {
    setSending(true)
    stickToBottom.current = true
    const replyWaId = replyTo?.wa_message_id || null
    const ok = await onSend({ location: loc, ...(replyWaId ? { reply_to: replyWaId } : {}) })
    setSending(false)
    if (ok) setReplyTo(null)
    return ok
  }

  const [avBg, avFg] = avatarColors(c.contact.id)
  let lastDay = ''
  const canSendNow = noteMode ? !!text.trim() : (!!text.trim() || files.length > 0)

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
          const quoted = m.reply_to || (m.reply_to_wa_id ? messages.find((x) => x.wa_message_id === m.reply_to_wa_id) : null)
          return (
            <div
              key={m.id}
              ref={(el) => { if (el) msgRefs.current[m.id] = el; else delete msgRefs.current[m.id] }}
              className={`msg-wrap ${highlightId === m.id ? 'highlight' : ''}`}
            >
              {showDay && <div className="day-pill">{day}</div>}
              <Bubble
                m={m}
                quoted={quoted}
                contactName={c.contact.display_name}
                canReply={canFreeForm && !!m.wa_message_id && m.wa_message_id.startsWith('wamid.')}
                onReply={() => pickReply(m)}
                onJumpQuoted={jumpToMessage}
              />
            </div>
          )
        })}
      </div>

      <footer className="composer">
        {replyTo && canFreeForm && !noteMode && (
          <div className="reply-bar">
            <div className="reply-bar-accent" />
            <div className="reply-bar-body">
              <div className="reply-bar-sender">
                Replying to {replyTo.direction === 'out' ? (replyTo.user?.name || 'You') : c.contact.display_name}
              </div>
              <div className="reply-bar-text">{quotedSummary(replyTo)}</div>
            </div>
            {(replyTo.type === 'image' || replyTo.type === 'sticker') && replyTo.media_url && (
              <img className="quoted-thumb" src={replyTo.media_url} alt="" />
            )}
            <button type="button" className="icon-btn" aria-label="Cancel reply" onClick={() => setReplyTo(null)}>
              <IconX size={16} />
            </button>
          </div>
        )}
        {quickReplies.length > 0 && canFreeForm && !noteMode && !recording && (
          <div className="quick-row">
            {quickReplies.map((q) => (
              <button key={q.id} className="quick" onClick={() => setText(q.body)}>Quick reply: {q.title}</button>
            ))}
          </div>
        )}
        {files.length > 0 && !recording && (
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
        ) : recording ? (
          <div className="rec-bar">
            <button type="button" className="icon-btn round danger-icon" aria-label="Cancel voice recording" title="Cancel" onClick={() => finishRecording('cancel')}>
              <IconTrash size={20} />
            </button>
            <div className="rec-status">
              <span className="rec-dot" />
              <span className="rec-time">{formatTimer(recSeconds)}</span>
              <span className="muted small">Recording voice note…</span>
            </div>
            <button type="button" className="send-btn" aria-label="Send voice note" title="Send voice note" disabled={sending} onClick={() => finishRecording('send')}>
              <IconSend size={20} />
            </button>
          </div>
        ) : (
          <form className="composer-row" onSubmit={submit}>
            <input ref={fileRef} type="file" multiple hidden onChange={(e) => { const picked = Array.from(e.target.files || []); if (picked.length) setFiles((prev) => [...prev, ...picked]); e.target.value = '' }} />
            <button type="button" className="icon-btn round" aria-label="Attach files" title="Attach photos or files (multiple allowed)" disabled={noteMode || sending} onClick={() => fileRef.current.click()}><IconAttach size={22} /></button>
            <button type="button" className="icon-btn round" aria-label="Send location" title="Send location" disabled={noteMode || sending} onClick={() => setShowLocation(true)}><IconPin size={20} /></button>
            <button type="button" className="btn-white" onClick={onOpenTemplates}><IconTemplate size={18} />Template</button>
            <button type="button" className={`btn-white ${noteMode ? 'note-on' : ''}`} onClick={() => setNoteMode((v) => !v)} title="Internal note (not sent to customer)"><IconNote size={18} />Note</button>
            <label className={`composer-input ${noteMode ? 'note' : ''}`}>
              <textarea
                ref={inputRef}
                aria-label="Type a message"
                rows={1}
                placeholder={noteMode ? 'Internal note — only your team sees this' : files.length ? `Add a caption for ${files.length} file${files.length > 1 ? 's' : ''} (optional)` : replyTo ? 'Type your reply…' : 'Type a message'}
                value={text}
                onChange={(e) => setText(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey) submit(e) }}
              />
            </label>
            {canSendNow ? (
              <button type="submit" className="send-btn" aria-label="Send" disabled={sending}><IconSend size={20} /></button>
            ) : (
              <button type="button" className="send-btn" aria-label="Record voice note" title="Record voice note" disabled={sending} onClick={startRecording}><IconMic size={20} /></button>
            )}
          </form>
        )}
      </footer>
      {showLocation && (
        <LocationModal
          contactName={c.contact.display_name}
          onClose={() => setShowLocation(false)}
          onResolve={onResolveLocation}
          onSend={sendLocation}
        />
      )}
    </main>
  )
}

function Bubble({ m, quoted, contactName, canReply, onReply, onJumpQuoted }) {
  if (m.direction === 'note') {
    return <div className="note-pill">Internal note by {m.user?.name || 'staff'}: {m.body}</div>
  }
  const out = m.direction === 'out'
  return (
    <div className={`msg-row ${out ? 'out' : 'in'}`}>
      {out && canReply && (
        <button type="button" className="reply-btn" title="Reply / Tag message" aria-label="Reply to message" onClick={onReply}>
          <IconReply size={16} />
        </button>
      )}
      <div className={`bubble ${out ? 'out' : 'in'} ${m.type === 'image' || m.type === 'video' ? 'media' : ''}`}>
        {out && m.user && <div className="bubble-author">{m.user.name}</div>}
        {m.type === 'template' && <div className="bubble-tag">Template</div>}
        {quoted && (
          <button type="button" className="quoted-card" onClick={() => quoted.id && onJumpQuoted?.(quoted.id)}>
            <div className="quoted-accent" />
            <div className="quoted-body">
              <div className="quoted-sender">
                {quoted.direction === 'out' ? (quoted.sender || quoted.user?.name || 'You') : contactName}
              </div>
              <div className="quoted-text">{quotedSummary(quoted)}</div>
            </div>
            {(quoted.type === 'image' || quoted.type === 'sticker') && quoted.media_url && (
              <img className="quoted-thumb" src={quoted.media_url} alt="" />
            )}
          </button>
        )}
        <Content m={m} />
        <div className="bubble-time">
          {clockTime(m.created_at)}
          {out && <Ticks status={m.status} />}
        </div>
        {m.status === 'failed' && <div className="bubble-error">{m.error || 'Not delivered'}</div>}
      </div>
      {!out && canReply && (
        <button type="button" className="reply-btn" title="Reply / Tag message" aria-label="Reply to message" onClick={onReply}>
          <IconReply size={16} />
        </button>
      )}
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
      return m.media_url ? (
        <div className="audio-bubble">
          {m.voice && <div className="audio-label"><IconMic size={13} /> Voice message</div>}
          <audio src={m.media_url} controls preload="metadata" style={{ width: 280 }} />
        </div>
      ) : <div className="muted small">Voice message</div>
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
      const title = loc?.name || m.body || 'Shared location'
      const sub = loc?.address || (loc ? `${Number(loc.latitude).toFixed(5)}, ${Number(loc.longitude).toFixed(5)}` : '')
      return (
        <a className="loc-card" href={href || undefined} target="_blank" rel="noreferrer">
          <div className="loc-pin-badge"><IconPin size={18} /></div>
          <div className="loc-card-body">
            <div className="loc-card-title">{title}</div>
            {sub && sub !== title && <div className="loc-card-sub">{sub}</div>}
            {href && <div className="loc-card-link">Open in Google Maps ↗</div>}
          </div>
        </a>
      )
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
