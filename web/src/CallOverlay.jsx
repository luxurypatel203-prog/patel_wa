// WhatsApp Business Calling UI + WebRTC (RTCPeerConnection) hook
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { api } from './api.js'
import { IconMic, IconMicOff, IconPhone, IconPhoneOff } from './icons.jsx'
import { avatarColors, initials } from './utils.js'

const ICE_CONFIG = {
  iceServers: [
    { urls: 'stun:stun.l.google.com:19302' },
    { urls: 'stun:stun1.l.google.com:19302' },
  ],
}

function waitForIceGathering(pc, timeoutMs = 2000) {
  if (pc.iceGatheringState === 'complete') return Promise.resolve()
  return new Promise((resolve) => {
    const timer = setTimeout(() => {
      pc.removeEventListener('icegatheringstatechange', onChange)
      resolve()
    }, timeoutMs)
    const onChange = () => {
      if (pc.iceGatheringState === 'complete') {
        clearTimeout(timer)
        pc.removeEventListener('icegatheringstatechange', onChange)
        resolve()
      }
    }
    pc.addEventListener('icegatheringstatechange', onChange)
  })
}

function formatTimer(seconds) {
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

export function useWhatsAppCall({ showError }) {
  const [call, setCall] = useState(null) // { callId, conversationId, direction, status, contact, sdpOffer, connectedAt }
  const [muted, setMuted] = useState(false)
  const [busy, setBusy] = useState(false)
  const [elapsed, setElapsed] = useState(0)

  const callRef = useRef(null)
  callRef.current = call
  const pcRef = useRef(null)
  const localStreamRef = useRef(null)
  const remoteAudioRef = useRef(null)
  const answeredHereRef = useRef(false)

  const cleanupMedia = useCallback(() => {
    if (localStreamRef.current) {
      localStreamRef.current.getTracks().forEach((t) => t.stop())
      localStreamRef.current = null
    }
    if (pcRef.current) {
      pcRef.current.ontrack = null
      pcRef.current.onconnectionstatechange = null
      pcRef.current.close()
      pcRef.current = null
    }
    if (remoteAudioRef.current) {
      remoteAudioRef.current.srcObject = null
    }
    answeredHereRef.current = false
    setMuted(false)
    setBusy(false)
    setElapsed(0)
  }, [])

  // Call duration timer
  useEffect(() => {
    if (!call || call.status !== 'connected' || !call.connectedAt) return
    const tick = () => setElapsed(Math.max(0, Math.floor((Date.now() - call.connectedAt) / 1000)))
    tick()
    const id = setInterval(tick, 1000)
    return () => clearInterval(id)
  }, [call?.status, call?.connectedAt])

  // Gentle synthesized ringtone while incoming call is ringing
  useEffect(() => {
    if (!call || call.direction !== 'in' || call.status !== 'ringing') return
    let ctx
    let timer
    const ringOnce = () => {
      try {
        ctx = ctx || new (window.AudioContext || window.webkitAudioContext)()
        if (ctx.state === 'suspended') ctx.resume().catch(() => {})
        const now = ctx.currentTime
        ;[0, 0.35].forEach((offset) => {
          const osc = ctx.createOscillator()
          const gain = ctx.createGain()
          osc.type = 'sine'
          osc.frequency.setValueAtTime(offset === 0 ? 523.25 : 659.25, now + offset)
          gain.gain.setValueAtTime(0.0001, now + offset)
          gain.gain.exponentialRampToValueAtTime(0.14, now + offset + 0.03)
          gain.gain.exponentialRampToValueAtTime(0.0001, now + offset + 0.28)
          osc.connect(gain)
          gain.connect(ctx.destination)
          osc.start(now + offset)
          osc.stop(now + offset + 0.3)
        })
      } catch { /* autoplay blocked */ }
    }
    ringOnce()
    timer = setInterval(ringOnce, 2200)
    return () => {
      clearInterval(timer)
      if (ctx) ctx.close().catch(() => {})
    }
  }, [call?.callId, call?.direction, call?.status])

  // Check if there is already a ringing call when opening the portal
  useEffect(() => {
    api.get('/calls/active').then((r) => {
      const ringing = (r.data || []).find((c) => c.direction === 'in' && c.status === 'ringing')
      if (ringing && !callRef.current) setCall(ringing)
    }).catch(() => {})
    return () => cleanupMedia()
  }, [cleanupMedia])

  const createPeer = async () => {
    if (!navigator.mediaDevices?.getUserMedia) {
      throw new Error('Microphone access requires HTTPS or localhost.')
    }
    const stream = await navigator.mediaDevices.getUserMedia({
      audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
      video: false,
    })
    localStreamRef.current = stream
    const pc = new RTCPeerConnection(ICE_CONFIG)
    pcRef.current = pc
    stream.getTracks().forEach((track) => pc.addTrack(track, stream))
    pc.ontrack = (event) => {
      const audioEl = remoteAudioRef.current
      if (audioEl) {
        audioEl.srcObject = event.streams[0] || new MediaStream([event.track])
        audioEl.play().catch(() => {})
      }
    }
    pc.onconnectionstatechange = () => {
      if (pc.connectionState === 'failed' || pc.connectionState === 'closed') {
        console.warn('[webrtc] connection state:', pc.connectionState)
      }
    }
    return pc
  }

  // ---- Incoming call handlers
  const handleCallIncoming = useCallback((data) => {
    if (callRef.current && callRef.current.status === 'connected') return
    setCall(data)
    if (document.visibilityState !== 'visible' && 'Notification' in window && Notification.permission === 'granted') {
      new Notification('Incoming WhatsApp Call', { body: data.contact?.display_name || data.contact?.phone || 'Customer calling...' })
    }
  }, [])

  const handleCallAnswered = useCallback(async ({ callId, sdpAnswer }) => {
    if (callRef.current?.callId !== callId || !pcRef.current) return
    try {
      await pcRef.current.setRemoteDescription({ type: 'answer', sdp: sdpAnswer })
      setCall((c) => (c && c.callId === callId ? { ...c, status: 'connected', connectedAt: Date.now() } : c))
    } catch (e) {
      showError('Call audio connection failed: ' + (e.message || e))
      cleanupMedia()
      setCall(null)
    }
  }, [cleanupMedia, showError])

  const handleCallAccepted = useCallback(({ callId }) => {
    // Another browser tab/agent accepted the ringing call -> stop ringing here
    if (callRef.current?.callId === callId && !answeredHereRef.current) {
      cleanupMedia()
      setCall(null)
    }
  }, [cleanupMedia])

  const handleCallTerminated = useCallback(({ callId }) => {
    if (callRef.current?.callId === callId) {
      cleanupMedia()
      setCall(null)
    }
  }, [cleanupMedia])

  const handleCallStatus = useCallback(({ callId, status }) => {
    if (callRef.current?.callId !== callId) return
    const st = String(status || '').toUpperCase()
    if (st === 'RINGING') setCall((c) => (c ? { ...c, status: 'ringing' } : c))
    else if (st === 'REJECTED' || st === 'TERMINATED') {
      cleanupMedia()
      setCall(null)
    }
  }, [cleanupMedia])

  // ---- User actions
  const acceptCall = async () => {
    const current = callRef.current
    if (!current || busy) return
    setBusy(true)
    answeredHereRef.current = true
    try {
      setCall((c) => (c ? { ...c, status: 'connecting' } : c))
      const pc = await createPeer()
      await pc.setRemoteDescription({ type: 'offer', sdp: current.sdpOffer })
      const answer = await pc.createAnswer()
      await pc.setLocalDescription(answer)
      await waitForIceGathering(pc)
      await api.post(`/calls/${encodeURIComponent(current.callId)}/accept`, { sdp: pc.localDescription.sdp })
      setCall((c) => (c && c.callId === current.callId ? { ...c, status: 'connected', connectedAt: Date.now() } : c))
    } catch (e) {
      showError(e.message || 'Could not answer call')
      cleanupMedia()
      setCall(null)
    } finally {
      setBusy(false)
    }
  }

  const rejectCall = async () => {
    const current = callRef.current
    if (!current) return
    cleanupMedia()
    setCall(null)
    await api.post(`/calls/${encodeURIComponent(current.callId)}/reject`).catch(() => {})
  }

  const endCall = async () => {
    const current = callRef.current
    if (!current) return
    const id = current.callId
    cleanupMedia()
    setCall(null)
    await api.post(`/calls/${encodeURIComponent(id)}/terminate`).catch(() => {})
  }

  const startCall = async (conversation) => {
    if (!conversation) return
    if (callRef.current) {
      showError('Another call is already active.')
      return
    }
    setBusy(true)
    answeredHereRef.current = true
    try {
      const pc = await createPeer()
      const offer = await pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: false })
      await pc.setLocalDescription(offer)
      await waitForIceGathering(pc)
      const r = await api.post(`/conversations/${conversation.id}/call`, { sdp: pc.localDescription.sdp })
      setCall({
        callId: r.data.callId,
        conversationId: conversation.id,
        direction: 'out',
        status: 'ringing',
        contact: conversation.contact,
        startedAt: r.data.startedAt,
      })
    } catch (e) {
      cleanupMedia()
      showError(e.message || 'Could not place call. Ask customer for call permission first.')
    } finally {
      setBusy(false)
    }
  }

  const toggleMute = () => {
    if (!localStreamRef.current) return
    const next = !muted
    localStreamRef.current.getAudioTracks().forEach((t) => { t.enabled = !next })
    setMuted(next)
  }

  const handlers = useMemo(() => ({
    onCallIncoming: handleCallIncoming,
    onCallAnswered: handleCallAnswered,
    onCallAccepted: handleCallAccepted,
    onCallTerminated: handleCallTerminated,
    onCallStatus: handleCallStatus,
  }), [handleCallIncoming, handleCallAnswered, handleCallAccepted, handleCallTerminated, handleCallStatus])

  return {
    call,
    muted,
    busy,
    elapsed,
    remoteAudioRef,
    startCall,
    acceptCall,
    rejectCall,
    endCall,
    toggleMute,
    handlers,
  }
}

export function CallOverlay({ call, muted, busy, elapsed, remoteAudioRef, onAccept, onReject, onEnd, onToggleMute, onOpenChat }) {
  return (
    <>
      <audio ref={remoteAudioRef} autoPlay playsInline />
      {call && (
        <div className={`call-overlay ${call.status}`} role="dialog" aria-label="WhatsApp Voice Call">
          <div className="call-info" onClick={() => call.conversationId && onOpenChat?.(call.conversationId)}>
            <div className="call-avatar" style={{ background: avatarColors(call.contact?.id || 1)[0], color: avatarColors(call.contact?.id || 1)[1] }}>
              {initials(call.contact?.display_name || '?')}
            </div>
            <div style={{ minWidth: 0 }}>
              <div className="call-name">{call.contact?.display_name || call.contact?.phone || 'WhatsApp Call'}</div>
              <div className="call-sub">
                {call.status === 'ringing' && (call.direction === 'in' ? 'Incoming WhatsApp voice call...' : 'Calling on WhatsApp...')}
                {call.status === 'connecting' && 'Connecting audio...'}
                {call.status === 'connected' && `Connected · ${formatTimer(elapsed)}`}
              </div>
            </div>
          </div>

          <div className="call-actions">
            {call.direction === 'in' && call.status === 'ringing' ? (
              <>
                <button className="call-btn call-btn-accept" disabled={busy} onClick={onAccept} title="Accept call">
                  <IconPhone size={18} /> Accept
                </button>
                <button className="call-btn call-btn-reject" disabled={busy} onClick={onReject} title="Decline call">
                  <IconPhoneOff size={18} /> Decline
                </button>
              </>
            ) : (
              <>
                {call.status === 'connected' && (
                  <button className={`call-btn call-btn-mute ${muted ? 'on' : ''}`} onClick={onToggleMute} title={muted ? 'Unmute' : 'Mute'}>
                    {muted ? <IconMicOff size={18} /> : <IconMic size={18} />}
                    {muted ? 'Unmute' : 'Mute'}
                  </button>
                )}
                <button className="call-btn call-btn-reject" onClick={onEnd} title="End call">
                  <IconPhoneOff size={18} /> End
                </button>
              </>
            )}
          </div>
        </div>
      )}
    </>
  )
}
