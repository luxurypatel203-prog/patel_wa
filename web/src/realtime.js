// Live updates from the Node server (Socket.io). Returns an unsubscribe function.
import { io } from 'socket.io-client'
import { API_URL, DEMO, getToken, setToken } from './api.js'
import { mockSubscribe } from './mock.js'

export function subscribeInbox({ onMessage, onMessageDeleted, onConversation, onCallIncoming, onCallAnswered, onCallAccepted, onCallTerminated, onCallStatus }) {
  if (DEMO) return mockSubscribe({ onMessage, onConversation })

  const socket = io(API_URL || undefined, { auth: { token: getToken() }, transports: ['websocket', 'polling'] })
  const forceLogout = () => {
    socket.disconnect()
    setToken(null)
    window.dispatchEvent(new Event('auth:logout'))
  }
  socket.on('auth.logout', forceLogout)
  socket.on('message.saved', (e) => onMessage(e.message, e.conversation))
  if (onMessageDeleted) socket.on('message.deleted', (e) => onMessageDeleted(e))
  socket.on('conversation.updated', (e) => onConversation(e.conversation))
  if (onCallIncoming) socket.on('call.incoming', onCallIncoming)
  if (onCallAnswered) socket.on('call.answered', onCallAnswered)
  if (onCallAccepted) socket.on('call.accepted', onCallAccepted)
  if (onCallTerminated) socket.on('call.terminated', onCallTerminated)
  if (onCallStatus) socket.on('call.status', onCallStatus)
  socket.on('connect_error', (err) => {
    console.warn('Realtime connection failed:', err.message)
    if (err?.message === 'unauthorized') forceLogout()
  })

  return () => socket.disconnect()
}
