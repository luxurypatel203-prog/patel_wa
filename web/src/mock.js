// Fake backend used when VITE_DEMO=true, so the UI can be previewed without Laravel.
const now = Date.now()
const ago = (min) => new Date(now - min * 60000).toISOString()

const team = [
  { id: 1, name: 'Sonu K.', email: 'admin@example.com', role: 'admin', is_active: true },
  { id: 2, name: 'Aman', email: 'aman@example.com', role: 'agent', is_active: true },
]

const people = [
  ['Rahul Sharma', '919800000210', 'New lead', 1, 0, 20],
  ['Priya Verma', '919800000311', 'Paid', 2, 2, 25],
  ['Kanchan Villa', '919800000412', 'Follow-up', 1, 1, 52],
  ['Ankit Jain', '919800000513', 'Support', null, 1, 96],
  ['Neha Gupta', '919800000614', 'Paid', 2, 0, 131],
  ['Vikas Meena', '919800000715', 'Support', null, 3, 1500],
  ['Mohit Agarwal', '919800000816', 'Expired', 1, 0, 1700],
]
const previews = ['Got it, thanks! I will send you a quote today.', 'Payment done, please check the screenshot', 'Can we shoot the reel this Sunday?', 'Voice message', 'Thank you so much!', 'Website is not loading on mobile', 'Template: Order confirmation']

let conversations = people.map(([name, wa, label, assignee, unread, mins], i) => ({
  id: i + 1,
  status: 'open',
  unread_count: unread,
  last_message_preview: previews[i],
  last_message_at: ago(mins),
  window_expires_at: mins < 1440 ? new Date(now - mins * 60000 + 86400000).toISOString() : new Date(now - 60000).toISOString(),
  window_open: mins < 1440,
  assignee: assignee ? { id: assignee, name: team[assignee - 1].name } : null,
  contact: {
    id: i + 1, wa_id: wa, phone: '+' + wa, name, profile_name: name, display_name: name,
    labels: [label], source: i === 0 ? 'Website chat button' : 'WhatsApp', blocked: false, created_at: ago(mins + 30),
    notes: i === 0 ? [{ id: 1, body: 'Wants store live before the sale. Budget to be discussed on call.', user: 'Sonu K.', created_at: ago(15) }] : [],
  },
}))

let nextId = 100
const messages = {
  1: [
    { id: 1, direction: 'in', type: 'text', body: 'Hello, I saw your website. Do you make Shopify stores? I need one for my clothing brand.', status: 'received', created_at: ago(40) },
    { id: 2, direction: 'out', type: 'text', body: 'Hi Rahul! Yes, we do. Could you share how many products you have and a reference store you like?', status: 'read', user: team[0], created_at: ago(38) },
    { id: 3, direction: 'in', type: 'text', body: 'Around 40 products. Sharing my brand deck.', status: 'received', created_at: ago(31) },
    { id: 4, direction: 'in', type: 'document', body: null, file_name: 'Brand_Deck_2026.pdf', file_size: 2400000, media_url: '#', status: 'received', created_at: ago(31) },
    { id: 5, direction: 'in', type: 'audio', media_url: null, status: 'received', created_at: ago(30) },
    { id: 6, direction: 'out', type: 'text', body: 'Got it, thanks! I will go through the deck and send you a quote with timeline today.', status: 'delivered', user: team[0], created_at: ago(20) },
    { id: 7, direction: 'note', type: 'text', body: 'Hot lead — follow up by evening', status: 'sent', user: team[0], created_at: ago(18) },
  ],
}

const templates = [
  { id: 1, name: 'order_confirmation', language: 'en', category: 'UTILITY', status: 'APPROVED', body: 'Hi {{1}}, your order {{2}} is confirmed. Thank you for shopping with us!', param_count: 2 },
  { id: 2, name: 'follow_up', language: 'en', category: 'MARKETING', status: 'APPROVED', body: 'Hi {{1}}, just checking in. Are you still interested? Reply here and we will help you.', param_count: 1 },
]
const quickReplies = [
  { id: 1, title: 'Pricing', body: 'Sure, please share your requirements and we will send you a quote.' },
  { id: 2, title: 'Portfolio link', body: 'Here is our recent work: [YOUR PORTFOLIO LINK]' },
  { id: 3, title: 'Book a call', body: 'Would you like to book a quick call? Please share a time that suits you.' },
]

let listeners = []
export function mockSubscribe(l) {
  listeners.push(l)
  return () => (listeners = listeners.filter((x) => x !== l))
}

const delay = (v) => new Promise((r) => setTimeout(() => r(structuredClone(v)), 120))

export function mockApi(method, path, body) {
  const url = new URL(path, 'http://x')
  const p = url.pathname
  let m

  if (p === '/login') return delay({ token: 'demo', user: team[0] })
  if (p === '/me') return delay({ user: team[0] })
  if (p === '/logout') return delay({ ok: true })
  if (p === '/team') return delay({ data: team })
  if (p === '/templates') return delay({ data: templates })
  if (p === '/templates/sync') return delay({ data: templates, synced: templates.length })
  if (p === '/quick-replies') return delay({ data: quickReplies })

  if (p === '/conversations' && method === 'GET') {
    const f = url.searchParams.get('filter') || 'all'
    const s = (url.searchParams.get('search') || '').toLowerCase()
    let list = [...conversations].sort((a, b) => b.last_message_at.localeCompare(a.last_message_at))
    if (f === 'unread') list = list.filter((c) => c.unread_count > 0)
    if (f === 'mine') list = list.filter((c) => c.assignee?.id === 1)
    if (f === 'unassigned') list = list.filter((c) => !c.assignee)
    if (f === 'expired') list = list.filter((c) => !c.window_open)
    if (f === 'resolved') list = list.filter((c) => c.status === 'resolved')
    if (s) list = list.filter((c) => (c.contact.display_name + c.contact.wa_id + c.last_message_preview).toLowerCase().includes(s))
    return delay({ data: list, counts: { unread: conversations.filter((c) => c.unread_count).length } })
  }
  if (p === '/conversations' && method === 'POST') {
    const id = conversations.length + 1
    const c = { ...conversations[0], id, unread_count: 0, window_open: false, window_expires_at: null, last_message_preview: 'New chat', last_message_at: new Date().toISOString(),
      contact: { ...conversations[0].contact, id, name: body.name || null, display_name: body.name || body.phone, phone: body.phone, labels: [], notes: [] } }
    conversations.push(c)
    return delay({ data: c })
  }
  if ((m = p.match(/^\/conversations\/(\d+)$/))) {
    const c = conversations.find((x) => x.id === +m[1])
    if (method === 'PATCH') {
      if ('assigned_user_id' in body) c.assignee = body.assigned_user_id ? { id: body.assigned_user_id, name: team.find((t) => t.id === +body.assigned_user_id).name } : null
      if (body.status) c.status = body.status
    }
    return delay({ data: c })
  }
  if ((m = p.match(/^\/conversations\/(\d+)\/read$/))) {
    const c = conversations.find((x) => x.id === +m[1])
    c.unread_count = 0
    return delay({ ok: true })
  }
  if ((m = p.match(/^\/conversations\/(\d+)\/messages$/))) {
    const id = +m[1]
    const c = conversations.find((x) => x.id === id)
    if (method === 'GET') {
      const list = messages[id] || [{ id: id * 10, direction: 'in', type: 'text', body: c.last_message_preview, status: 'received', created_at: c.last_message_at }]
      return delay({ data: url.searchParams.get('before') ? [] : list })
    }
    let msg
    if (body instanceof FormData) {
      const file = body.get('file')
      msg = { type: file.type.startsWith('image/') ? 'image' : 'document', file_name: file.name, file_size: file.size, media_url: URL.createObjectURL(file), body: body.get('caption') || null }
    } else if (body.note) msg = { direction: 'note', type: 'text', body: body.note }
    else if (body.template_id) {
      const t = templates.find((x) => x.id === +body.template_id)
      let txt = t.body
      ;(body.params || []).forEach((v, i) => (txt = txt.replace(`{{${i + 1}}}`, v)))
      msg = { type: 'template', body: txt }
    } else msg = { type: 'text', body: body.text }
    msg = { direction: 'out', status: msg.direction === 'note' ? 'sent' : 'sent', user: team[0], created_at: new Date().toISOString(), ...msg, id: nextId++ }
    ;(messages[id] ||= []).push(msg)
    c.last_message_at = msg.created_at
    c.last_message_preview = msg.body || msg.file_name
    if (msg.direction === 'out') {
      setTimeout(() => { msg.status = 'delivered'; listeners.forEach((l) => l.onMessage({ ...msg, conversation_id: id }, c)) }, 1200)
      setTimeout(() => { msg.status = 'read'; listeners.forEach((l) => l.onMessage({ ...msg, conversation_id: id }, c)) }, 2600)
    }
    return delay({ data: { ...msg, conversation_id: id } })
  }
  if ((m = p.match(/^\/contacts\/(\d+)$/))) {
    const c = conversations.find((x) => x.contact.id === +m[1])
    Object.assign(c.contact, body)
    if (body.name) c.contact.display_name = body.name
    return delay({ data: c.contact })
  }
  if ((m = p.match(/^\/contacts\/(\d+)\/notes$/))) {
    const c = conversations.find((x) => x.contact.id === +m[1])
    c.contact.notes.unshift({ id: nextId++, body: body.body, user: 'Sonu K.', created_at: new Date().toISOString() })
    return delay({ data: c.contact })
  }
  return delay({ ok: true })
}
