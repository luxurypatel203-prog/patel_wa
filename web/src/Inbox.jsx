import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from './api.js'
import { subscribeInbox } from './realtime.js'
import ChatList from './ChatList.jsx'
import ChatView from './ChatView.jsx'
import ContactPanel from './ContactPanel.jsx'
import { TemplateModal, NewChatModal, AdminUsersModal } from './Modals.jsx'
import { CallOverlay, useWhatsAppCall } from './CallOverlay.jsx'
import { IconChat, IconLogout, IconTemplate, IconContacts, IconTeam, LogoPL } from './icons.jsx'
import { initials } from './utils.js'

export default function Inbox({ user, onLogout }) {
  const [filter, setFilter] = useState('all')
  const [search, setSearch] = useState('')
  const [conversations, setConversations] = useState([])
  const [totalConvs, setTotalConvs] = useState(0)
  const [hasMoreConvs, setHasMoreConvs] = useState(false)
  const [loadingMoreConvs, setLoadingMoreConvs] = useState(false)
  const [unreadTotal, setUnreadTotal] = useState(0)
  const [activeId, setActiveId] = useState(null)
  const [messages, setMessages] = useState({}) // conversationId -> [messages]
  const [hasMoreMessages, setHasMoreMessages] = useState({}) // conversationId -> boolean
  const [team, setTeam] = useState([])
  const [templates, setTemplates] = useState([])
  const [quickReplies, setQuickReplies] = useState([])
  const [modal, setModal] = useState(null) // 'template' | 'new'
  const [toast, setToast] = useState('')
  const activeRef = useRef(null)
  const convPageRef = useRef(1)
  const loadingMoreRef = useRef(false)
  activeRef.current = activeId

  const active = conversations.find((c) => c.id === activeId) || null

  const showError = useCallback((e) => { setToast(e.message || String(e)); setTimeout(() => setToast(''), 5000) }, [])
  const waCall = useWhatsAppCall({ showError })

  // ---- load conversation list (re-run on filter/search)
  const loadList = useCallback(async () => {
    try {
      const qs = new URLSearchParams({ filter, search, page: '1' })
      const r = await api.get(`/conversations?${qs}`)
      setConversations(r.data)
      setUnreadTotal(r.counts?.unread ?? 0)
      setTotalConvs(r.meta?.total ?? r.counts?.total ?? r.data.length)
      setHasMoreConvs(!!r.meta?.has_more)
      convPageRef.current = 1
    } catch (e) { showError(e) }
  }, [filter, search])

  const loadMoreConversations = useCallback(async () => {
    if (!hasMoreConvs || loadingMoreRef.current) return
    loadingMoreRef.current = true
    setLoadingMoreConvs(true)
    try {
      const nextPage = convPageRef.current + 1
      const qs = new URLSearchParams({ filter, search, page: String(nextPage) })
      const r = await api.get(`/conversations?${qs}`)
      setConversations((prev) => {
        const seen = new Set(prev.map((c) => c.id))
        const extra = (r.data || []).filter((c) => !seen.has(c.id))
        return [...prev, ...extra]
      })
      setTotalConvs(r.meta?.total ?? r.counts?.total ?? 0)
      setHasMoreConvs(!!r.meta?.has_more)
      convPageRef.current = nextPage
    } catch (e) {
      showError(e)
    } finally {
      loadingMoreRef.current = false
      setLoadingMoreConvs(false)
    }
  }, [filter, search, hasMoreConvs, showError])

  useEffect(() => {
    const t = setTimeout(loadList, search ? 300 : 0)
    return () => clearTimeout(t)
  }, [loadList, search])

  useEffect(() => {
    api.get('/team').then((r) => setTeam(r.data)).catch(() => {})
    api.get('/templates').then((r) => setTemplates(r.data)).catch(() => {})
    api.get('/quick-replies').then((r) => setQuickReplies(r.data)).catch(() => {})
  }, [])

  // ---- open a conversation
  const openConversation = useCallback(async (id) => {
    setActiveId(id)
    try {
      const r = await api.get(`/conversations/${id}/messages`)
      setMessages((m) => ({ ...m, [id]: r.data }))
      setHasMoreMessages((hm) => ({ ...hm, [id]: !!r.meta?.has_more }))
      await api.post(`/conversations/${id}/read`)
      setConversations((list) => list.map((c) => (c.id === id ? { ...c, unread_count: 0 } : c)))
      const full = await api.get(`/conversations/${id}`)
      upsertConversation(full.data)
    } catch (e) { showError(e) }
  }, [])

  const loadOlder = async () => {
    const convId = activeRef.current
    const list = messages[convId] || []
    if (!convId || !list.length) return false
    try {
      const r = await api.get(`/conversations/${convId}/messages?before=${list[0].id}`)
      setHasMoreMessages((hm) => ({ ...hm, [convId]: !!r.meta?.has_more }))
      if (r.data.length) {
        setMessages((m) => {
          const cur = m[convId] || []
          const seen = new Set(cur.map((x) => x.id))
          const older = r.data.filter((x) => !seen.has(x.id))
          return older.length ? { ...m, [convId]: [...older, ...cur] } : m
        })
      }
      return r.data.length > 0
    } catch (e) {
      showError(e)
      return false
    }
  }

  // ---- merging helpers (used by API replies and realtime events)
  const upsertConversation = (conv) => {
    if (!conv) return
    setConversations((list) => {
      const old = list.find((c) => c.id === conv.id)
      const merged = { ...old, ...conv, contact: { ...old?.contact, ...conv.contact } }
      if (activeRef.current === conv.id) merged.unread_count = 0
      return [merged, ...list.filter((c) => c.id !== conv.id)].sort((a, b) => (b.last_message_at || '').localeCompare(a.last_message_at || ''))
    })
  }

  const upsertMessage = (msg) => {
    setMessages((m) => {
      const list = m[msg.conversation_id]
      if (!list) return m
      const i = list.findIndex((x) => x.id === msg.id)
      const next = i >= 0 ? list.map((x) => (x.id === msg.id ? { ...x, ...msg } : x)) : [...list, msg]
      return { ...m, [msg.conversation_id]: next }
    })
  }

  const removeMessage = (convId, msgId) => {
    setMessages((m) => {
      const list = m[convId]
      if (!list) return m
      return { ...m, [convId]: list.filter((x) => x.id !== msgId) }
    })
  }

  // ---- realtime
  useEffect(() => {
    return subscribeInbox({
      onMessage: (msg, conv) => {
        upsertMessage(msg)
        upsertConversation(conv)
        if (msg.direction === 'in' && activeRef.current === msg.conversation_id && document.visibilityState === 'visible') {
          api.post(`/conversations/${msg.conversation_id}/read`).catch(() => {})
        }
        if (msg.direction === 'in' && document.visibilityState !== 'visible' && 'Notification' in window && Notification.permission === 'granted') {
          new Notification(conv?.contact?.display_name || 'New message', { body: msg.body || 'New media message' })
        }
      },
      onMessageDeleted: (e) => {
        if (e?.conversation_id && e?.id) removeMessage(e.conversation_id, e.id)
        if (e?.conversation) upsertConversation(e.conversation)
      },
      onConversation: upsertConversation,
      ...waCall.handlers,
    })
  }, [waCall.handlers])

  useEffect(() => {
    if ('Notification' in window && Notification.permission === 'default') Notification.requestPermission()
  }, [])

  useEffect(() => {
    document.title = unreadTotal ? `(${unreadTotal}) PL Inbox` : 'PL Inbox'
  }, [unreadTotal])

  // ---- actions
  const send = async (payload) => {
    try {
      const r = await api.post(`/conversations/${activeId}/messages`, payload)
      upsertMessage({ ...r.data, conversation_id: activeId })
      const preview = r.data.body || r.data.file_name || (r.data.type === 'audio' ? 'Voice message' : r.data.type === 'location' ? 'Location' : active.last_message_preview)
      upsertConversation({ ...active, last_message_at: r.data.created_at, last_message_preview: preview })
      if (r.data.status === 'failed') showError(r.data.error || 'Message failed')
      return true
    } catch (e) { showError(e); return false }
  }

  const deleteMessage = async (msgId) => {
    const convId = activeRef.current
    if (!convId || !msgId) return false
    try {
      const r = await api.del(`/conversations/${convId}/messages/${msgId}`)
      removeMessage(convId, msgId)
      if (r?.conversation) upsertConversation(r.conversation)
      return true
    } catch (e) {
      showError(e)
      return false
    }
  }

  const resolveLocation = (input) => api.post('/resolve-location', { input })
  const searchLocation = (q, lat, lng) => {
    const qs = new URLSearchParams({ q })
    if (Number.isFinite(lat) && Number.isFinite(lng)) {
      qs.set('lat', String(lat))
      qs.set('lng', String(lng))
    }
    return api.get(`/location/search?${qs}`)
  }
  const reverseLocation = (lat, lng) => api.get(`/location/reverse?lat=${lat}&lng=${lng}`)

  const updateConversation = async (patch) => {
    try { upsertConversation((await api.patch(`/conversations/${activeId}`, patch)).data) } catch (e) { showError(e) }
  }

  const updateContact = async (patch) => {
    try {
      const r = await api.patch(`/contacts/${active.contact.id}`, patch)
      upsertConversation({ ...active, contact: r.data })
    } catch (e) { showError(e) }
  }

  const addContactNote = async (body) => {
    try {
      const r = await api.post(`/contacts/${active.contact.id}/notes`, { body })
      upsertConversation({ ...active, contact: r.data })
    } catch (e) { showError(e) }
  }

  const syncTemplates = async () => {
    try { setTemplates((await api.post('/templates/sync')).data) } catch (e) { showError(e) }
  }

  const startChat = async ({ phone, name }) => {
    try {
      const r = await api.post('/conversations', { phone, name })
      upsertConversation(r.data)
      await openConversation(r.data.id)
      setModal('template')
    } catch (e) { showError(e) }
  }

  const requestCallPermission = async (conv) => {
    try {
      const r = await api.post(`/conversations/${conv.id}/call-permission`, {})
      upsertMessage({ ...r.data, conversation_id: conv.id })
      if (r.data.status === 'failed') showError(r.data.error || 'Call permission request failed')
      else showError('Call permission request sent to customer on WhatsApp!')
    } catch (e) { showError(e) }
  }

  return (
    <div className="app">
      <nav className="rail" aria-label="Main">
        <div className="rail-logo" style={{ background: 'transparent', padding: 0 }}><LogoPL size={38} /></div>
        <button className="rail-btn active" aria-label="Chats" title="Chats"><IconChat size={22} /></button>
        <button className="rail-btn" aria-label="Templates" title="Templates" onClick={() => active ? setModal('template') : showError('Open a chat to send a template')}><IconTemplate size={22} /></button>
        <button className="rail-btn" aria-label="New chat" title="New chat" onClick={() => setModal('new')}><IconContacts size={22} /></button>
        {user.role === 'admin' && (
          <button
            className={`rail-btn ${modal === 'team' ? 'active' : ''}`}
            aria-label="Manage users"
            title="Manage Users & Devices (Admin)"
            onClick={() => setModal('team')}
          >
            <IconTeam size={22} />
          </button>
        )}
        <div style={{ flex: 1 }} />
        <button className="rail-btn" aria-label="Log out" title="Log out" onClick={onLogout}><IconLogout size={22} /></button>
        <div className="rail-me" title={user.name}>{initials(user.name)}</div>
      </nav>

      <ChatList
        conversations={conversations}
        activeId={activeId}
        onOpen={openConversation}
        filter={filter}
        setFilter={setFilter}
        search={search}
        setSearch={setSearch}
        unreadTotal={unreadTotal}
        totalConvs={totalConvs}
        hasMore={hasMoreConvs}
        loadingMore={loadingMoreConvs}
        onLoadMore={loadMoreConversations}
        onNewChat={() => setModal('new')}
      />

      {active ? (
        <>
          <ChatView
            key={active.id}
            conversation={active}
            messages={messages[active.id] || []}
            hasMoreMessages={!!hasMoreMessages[active.id]}
            team={team}
            quickReplies={quickReplies}
            onSend={send}
            onDeleteMessage={deleteMessage}
            onResolveLocation={resolveLocation}
            onSearchLocation={searchLocation}
            onReverseLocation={reverseLocation}
            onError={showError}
            onLoadOlder={loadOlder}
            onUpdate={updateConversation}
            onOpenTemplates={() => setModal('template')}
            onStartCall={waCall.startCall}
            onRequestCallPermission={requestCallPermission}
            callBusy={waCall.busy || !!waCall.call}
          />
          <ContactPanel
            conversation={active}
            messages={messages[active.id] || []}
            onUpdateContact={updateContact}
            onAddNote={addContactNote}
            onOpenTemplates={() => setModal('template')}
          />
        </>
      ) : (
        <div className="empty-state">
          <div className="empty-icon"><IconChat size={40} /></div>
          <h2>Select a chat</h2>
          <p className="muted">New WhatsApp messages appear here instantly.</p>
        </div>
      )}

      {modal === 'template' && active && (
        <TemplateModal
          templates={templates}
          contactName={active.contact.display_name}
          onSync={syncTemplates}
          onClose={() => setModal(null)}
          onSend={async (template_id, params) => { if (await send({ template_id, params })) setModal(null) }}
        />
      )}
      {modal === 'new' && <NewChatModal onClose={() => setModal(null)} onStart={startChat} />}
      {modal === 'team' && user.role === 'admin' && (
        <AdminUsersModal
          currentUser={user}
          api={api}
          onClose={() => setModal(null)}
          onTeamChanged={setTeam}
          onToast={(msg) => showError(msg)}
        />
      )}
      <CallOverlay
        call={waCall.call}
        muted={waCall.muted}
        busy={waCall.busy}
        elapsed={waCall.elapsed}
        remoteAudioRef={waCall.remoteAudioRef}
        onAccept={waCall.acceptCall}
        onReject={waCall.rejectCall}
        onEnd={waCall.endCall}
        onToggleMute={waCall.toggleMute}
        onOpenChat={openConversation}
      />
      {toast && <div className="toast" role="alert">{toast}</div>}
    </div>
  )
}
