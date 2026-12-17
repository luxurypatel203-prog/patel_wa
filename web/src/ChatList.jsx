import { IconPlus, IconSearch } from './icons.jsx'
import { avatarColors, initials, labelColors, listTime } from './utils.js'

const FILTERS = [
  ['all', 'All'], ['unread', 'Unread'], ['mine', 'Mine'], ['unassigned', 'Unassigned'], ['expired', 'Expired'],
]

export default function ChatList({ conversations, activeId, onOpen, filter, setFilter, search, setSearch, unreadTotal, totalConvs, hasMore, loadingMore, onLoadMore, onNewChat }) {
  const onScroll = (e) => {
    if (!hasMore || loadingMore) return
    const el = e.currentTarget
    if (el.scrollHeight - el.scrollTop - el.clientHeight < 140) {
      onLoadMore?.()
    }
  }

  return (
    <section className="chatlist" aria-label="Chats">
      <div className="chatlist-head">
        <div>
          <h1>Chats</h1>
          <div className="muted small">WhatsApp Business · {totalConvs > 0 ? `${totalConvs} chats` : 'Connected'}</div>
        </div>
        <button className="icon-btn bordered" aria-label="New chat" onClick={onNewChat}><IconPlus /></button>
      </div>
      <div className="chatlist-search">
        <label className="search">
          <IconSearch size={18} />
          <input aria-label="Search chats" placeholder="Search name, number or message" value={search} onChange={(e) => setSearch(e.target.value)} />
        </label>
      </div>
      <div className="filters">
        {FILTERS.map(([k, label]) => (
          <button key={k} className={`chip ${filter === k ? 'on' : ''}`} onClick={() => setFilter(k)}>
            {label}{k === 'unread' && unreadTotal ? ` ${unreadTotal}` : ''}
          </button>
        ))}
      </div>
      <div className="chatlist-items" onScroll={onScroll}>
        {conversations.length === 0 && <div className="muted center pad">No chats here yet.</div>}
        {conversations.map((c) => {
          const [bg, fg] = avatarColors(c.contact?.id)
          const label = c.contact?.labels?.[0]
          const [lb, lf] = labelColors(label)
          return (
            <button key={c.id} className={`chat-item ${c.id === activeId ? 'active' : ''}`} onClick={() => onOpen(c.id)}>
              <div className="avatar" style={{ background: bg, color: fg }}>{initials(c.contact?.display_name)}</div>
              <div className="chat-item-body">
                <div className="row-between">
                  <span className="chat-name">{c.contact?.display_name}</span>
                  <span className="small" style={{ color: c.unread_count ? 'var(--accent)' : 'var(--muted2)' }}>{listTime(c.last_message_at)}</span>
                </div>
                <div className="row-between" style={{ marginTop: 4 }}>
                  <span className="chat-preview">{c.last_message_preview}</span>
                  {c.unread_count > 0 && <span className="badge">{c.unread_count}</span>}
                </div>
                <div className="chat-meta">
                  {label && <span className="tag" style={{ background: lb, color: lf }}>{label}</span>}
                  {!c.window_open && <span className="tag" style={{ background: '#F0F2F5', color: '#3B4A54' }}>Window closed</span>}
                  {c.status === 'resolved' && <span className="tag" style={{ background: '#DDF5E6', color: '#11643A' }}>Resolved</span>}
                  <span className="small muted">{c.assignee?.name || 'Unassigned'}</span>
                </div>
              </div>
            </button>
          )
        })}
        {hasMore && (
          <div className="load-more-wrap">
            <button className="btn-soft" disabled={loadingMore} onClick={onLoadMore}>
              {loadingMore ? 'Loading more chats…' : 'Load more chats'}
            </button>
          </div>
        )}
      </div>
    </section>
  )
}
