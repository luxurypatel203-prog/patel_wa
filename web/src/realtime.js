// Live updates from the Node server (Socket.io). Returns an unsubscribe function.
import { io } from 'socket.io-client'
import { API_URL, DEMO, getToken } from './api.js'
import { mockSubscribe } from './mock.js'

export function subscribeInbox({ onMessage, onConversation }) {
  if (DEMO) return mockSubscribe({ onMessage, onConversation })

  const socket = io(API_URL || undefined, { auth: { token: getToken() }, transports: ['websocket', 'polling'] })
  socket.on('message.saved', (e) => onMessage(e.message, e.conversation))
  socket.on('conversation.updated', (e) => onConversation(e.conversation))
  socket.on('connect_error', (err) => console.warn('Realtime connection failed:', err.message))

  return () => socket.disconnect()
}
