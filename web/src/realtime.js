// Live updates from the Node server (Socket.io). Returns an unsubscribe function.
import { io } from 'socket.io-client'
import { API_URL, DEMO, getToken } from './api.js'
import { mockSubscribe } from './mock.js'

export function subscribeInbox({ onMessage, onConversation, onCallIncoming, onCallAnswered, onCallAccepted, onCallTerminated, onCallStatus }) {
  if (DEMO) return mockSubscribe({ onMessage, onConversation })

  const socket = io(API_URL || undefined, { auth: { token: getToken() }, transports: ['websocket', 'polling'] })
  socket.on('message.saved', (e) => onMessage(e.message, e.conversation))
  socket.on('conversation.updated', (e) => onConversation(e.conversation))
  if (onCallIncoming) socket.on('call.incoming', onCallIncoming)
  if (onCallAnswered) socket.on('call.answered', onCallAnswered)
  if (onCallAccepted) socket.on('call.accepted', onCallAccepted)
  if (onCallTerminated) socket.on('call.terminated', onCallTerminated)
  if (onCallStatus) socket.on('call.status', onCallStatus)
  socket.on('connect_error', (err) => console.warn('Realtime connection failed:', err.message))

  return () => socket.disconnect()
}
