package com.wapatel.inbox.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import com.wapatel.inbox.data.ActiveCallDto
import com.wapatel.inbox.data.ApiClient
import com.wapatel.inbox.data.ConversationDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule

enum class CallStatus {
  RINGING_IN,
  RINGING_OUT,
  CONNECTING,
  CONNECTED,
}

data class CallUiState(
  val callId: String,
  val conversationId: Long,
  val callerName: String,
  val callerPhone: String,
  val direction: String, // "in" | "out"
  val status: CallStatus,
  val sdpOffer: String? = null,
  val connectedAtMs: Long? = null,
  val muted: Boolean = false,
  val speakerOn: Boolean = false,
  val busy: Boolean = false,
)

object WebRtcCallManager {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _callState = MutableStateFlow<CallUiState?>(null)
  val callState: StateFlow<CallUiState?> = _callState

  private val _callError = MutableStateFlow<String?>(null)
  val callError: StateFlow<String?> = _callError

  private lateinit var appContext: Context
  private var factory: PeerConnectionFactory? = null
  private var peerConnection: PeerConnection? = null
  private var audioSource: AudioSource? = null
  private var localAudioTrack: AudioTrack? = null
  private var iceGatheringDone: CompletableDeferred<Unit>? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var answeredHere = false
  private var cleanupJob: Job? = null

  fun init(context: Context) {
    appContext = context.applicationContext
  }

  fun clearError() {
    _callError.value = null
  }

  private fun ensureFactory(): PeerConnectionFactory {
    factory?.let { return it }
    PeerConnectionFactory.initialize(
      PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions(),
    )
    val adm = JavaAudioDeviceModule.builder(appContext)
      .setUseHardwareAcousticEchoCanceler(true)
      .setUseHardwareNoiseSuppressor(true)
      .createAudioDeviceModule()
    val created = PeerConnectionFactory.builder()
      .setAudioDeviceModule(adm)
      .createPeerConnectionFactory()
    adm.release()
    factory = created
    return created
  }

  private fun configureAudio(speaker: Boolean) {
    val am = appContext.getSystemService(AudioManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest == null) {
      val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
        )
        .build()
      audioFocusRequest = req
      am.requestAudioFocus(req)
    }
    am.mode = AudioManager.MODE_IN_COMMUNICATION
    @Suppress("DEPRECATION")
    am.isSpeakerphoneOn = speaker
  }

  private fun restoreAudio() {
    val am = appContext.getSystemService(AudioManager::class.java) ?: return
    @Suppress("DEPRECATION")
    am.isSpeakerphoneOn = false
    am.mode = AudioManager.MODE_NORMAL
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
      audioFocusRequest = null
    }
  }

  private fun createPeerConnection(): PeerConnection {
    cleanupMediaOnly()
    val pcFactory = ensureFactory()
    val iceServers = listOf(
      PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
      PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
    )
    val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
      sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
    }
    val gathering = CompletableDeferred<Unit>()
    iceGatheringDone = gathering

    val pc = pcFactory.createPeerConnection(
      rtcConfig,
      object : PeerConnection.Observer {
        override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {}
        override fun onIceConnectionReceivingChange(p0: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
          if (state == PeerConnection.IceGatheringState.COMPLETE) {
            gathering.complete(Unit)
          }
        }
        override fun onIceCandidate(candidate: IceCandidate?) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onDataChannel(dc: DataChannel?) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {}
      },
    ) ?: throw IllegalStateException("Could not initialize WebRTC peer connection")

    val constraints = MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
    }
    val source = pcFactory.createAudioSource(constraints)
    val track = pcFactory.createAudioTrack("wa_audio_0", source)
    track.setEnabled(true)
    pc.addTrack(track, listOf("wa_stream"))

    audioSource = source
    localAudioTrack = track
    peerConnection = pc
    configureAudio(speaker = false)
    return pc
  }

  private fun cleanupMediaOnly() {
    runCatching { localAudioTrack?.setEnabled(false) }
    runCatching { localAudioTrack?.dispose() }
    localAudioTrack = null
    runCatching { audioSource?.dispose() }
    audioSource = null
    runCatching { peerConnection?.close() }
    runCatching { peerConnection?.dispose() }
    peerConnection = null
    iceGatheringDone = null
    restoreAudio()
  }

  private fun clearCall() {
    answeredHere = false
    cleanupMediaOnly()
    _callState.value = null
    CallRingService.stop(appContext)
  }

  private suspend fun PeerConnection.setRemoteDesc(sdp: SessionDescription) {
    val deferred = CompletableDeferred<Unit>()
    setRemoteDescription(
      object : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription?) {}
        override fun onSetSuccess() { deferred.complete(Unit) }
        override fun onCreateFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "SDP error")) }
        override fun onSetFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "Set remote SDP failed")) }
      },
      sdp,
    )
    deferred.await()
  }

  private suspend fun PeerConnection.setLocalDesc(sdp: SessionDescription) {
    val deferred = CompletableDeferred<Unit>()
    setLocalDescription(
      object : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription?) {}
        override fun onSetSuccess() { deferred.complete(Unit) }
        override fun onCreateFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "SDP error")) }
        override fun onSetFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "Set local SDP failed")) }
      },
      sdp,
    )
    deferred.await()
  }

  private suspend fun PeerConnection.createOfferSuspend(): SessionDescription {
    val deferred = CompletableDeferred<SessionDescription>()
    val constraints = MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
    }
    createOffer(
      object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {
          if (sdp != null) deferred.complete(sdp) else deferred.completeExceptionally(Exception("Empty SDP offer"))
        }
        override fun onSetSuccess() {}
        override fun onCreateFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "Create offer failed")) }
        override fun onSetFailure(err: String?) {}
      },
      constraints,
    )
    return deferred.await()
  }

  private suspend fun PeerConnection.createAnswerSuspend(): SessionDescription {
    val deferred = CompletableDeferred<SessionDescription>()
    val constraints = MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
    }
    createAnswer(
      object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {
          if (sdp != null) deferred.complete(sdp) else deferred.completeExceptionally(Exception("Empty SDP answer"))
        }
        override fun onSetSuccess() {}
        override fun onCreateFailure(err: String?) { deferred.completeExceptionally(Exception(err ?: "Create answer failed")) }
        override fun onSetFailure(err: String?) {}
      },
      constraints,
    )
    return deferred.await()
  }

  // ---- Incoming triggers (Socket.io / FCM / Active Call Sync)

  fun onSocketIncomingCall(call: ActiveCallDto) {
    if (_callState.value?.status == CallStatus.CONNECTED) return
    val name = call.contact?.displayName ?: call.contact?.phone ?: "WhatsApp Call"
    val phone = call.contact?.phone.orEmpty()
    _callState.value = CallUiState(
      callId = call.callId,
      conversationId = call.conversationId,
      callerName = name,
      callerPhone = phone,
      direction = "in",
      status = CallStatus.RINGING_IN,
      sdpOffer = call.sdpOffer,
    )
    CallRingService.startRinging(appContext, call.callId, call.conversationId, name, phone)
  }

  fun onFcmIncomingCall(callId: String, conversationId: Long, callerName: String, callerPhone: String) {
    if (_callState.value?.callId == callId) return
    if (_callState.value?.status == CallStatus.CONNECTED) return
    _callState.value = CallUiState(
      callId = callId,
      conversationId = conversationId,
      callerName = callerName,
      callerPhone = callerPhone,
      direction = "in",
      status = CallStatus.RINGING_IN,
      sdpOffer = null,
    )
    CallRingService.startRinging(appContext, callId, conversationId, callerName, callerPhone)
  }

  fun onSocketCallAnswered(callId: String, sdpAnswer: String) {
    val current = _callState.value ?: return
    if (current.callId != callId) return
    val pc = peerConnection ?: return
    scope.launch {
      try {
        pc.setRemoteDesc(SessionDescription(SessionDescription.Type.ANSWER, sdpAnswer))
        val connectedAt = System.currentTimeMillis()
        _callState.value = _callState.value?.copy(status = CallStatus.CONNECTED, connectedAtMs = connectedAt)
        CallRingService.startOngoing(appContext, callId, current.conversationId, current.callerName, "Connected")
      } catch (e: Exception) {
        _callError.value = "Call audio failed: ${e.message}"
        clearCall()
      }
    }
  }

  fun onSocketCallAccepted(callId: String) {
    val current = _callState.value ?: return
    if (current.callId == callId && !answeredHere) {
      clearCall()
    }
  }

  fun onCallTerminated(callId: String) {
    val current = _callState.value ?: return
    if (current.callId == callId) {
      clearCall()
    }
  }

  fun onCallStatus(callId: String, status: String) {
    val current = _callState.value ?: return
    if (current.callId != callId) return
    val st = status.uppercase()
    if (st == "REJECTED" || st == "TERMINATED") {
      clearCall()
    }
  }

  suspend fun syncActiveCallsOnResume() {
    runCatching {
      val list = ApiClient.getActiveCalls()
      val ringing = list.firstOrNull { it.direction == "in" && it.status == "ringing" }
      if (ringing != null && _callState.value == null) {
        onSocketIncomingCall(ringing)
      }
    }
  }

  // ---- User actions

  fun startOutgoingCall(conversation: ConversationDto) {
    if (_callState.value != null) {
      _callError.value = "Another call is already active."
      return
    }
    val name = conversation.contact.displayName
    val phone = conversation.contact.phone
    answeredHere = true
    _callState.value = CallUiState(
      callId = "pending",
      conversationId = conversation.id,
      callerName = name,
      callerPhone = phone,
      direction = "out",
      status = CallStatus.RINGING_OUT,
      busy = true,
    )

    scope.launch {
      try {
        val pc = createPeerConnection()
        val offer = pc.createOfferSuspend()
        pc.setLocalDesc(offer)
        withTimeoutOrNull(2000L) { iceGatheringDone?.await() }
        val sdp = pc.localDescription?.description ?: offer.description
        val res = ApiClient.startCall(conversation.id, sdp)
        _callState.value = _callState.value?.copy(
          callId = res.callId,
          status = CallStatus.RINGING_OUT,
          busy = false,
        )
        CallRingService.startOngoing(appContext, res.callId, conversation.id, name, "Calling on WhatsApp...")
      } catch (e: Exception) {
        _callError.value = e.message ?: "Could not place call. Ask customer for call permission first."
        clearCall()
      }
    }
  }

  fun acceptIncomingCall(callIdOverride: String? = null) {
    val current = _callState.value
    val targetCallId = callIdOverride ?: current?.callId ?: return
    if (current?.busy == true) return
    answeredHere = true
    _callState.value = current?.copy(status = CallStatus.CONNECTING, busy = true)

    scope.launch {
      try {
        var offerSdp = _callState.value?.sdpOffer
        var convId = _callState.value?.conversationId ?: 0L
        var name = _callState.value?.callerName ?: "WhatsApp Call"
        var phone = _callState.value?.callerPhone ?: ""

        if (offerSdp.isNullOrBlank()) {
          val active = ApiClient.getActiveCalls().firstOrNull { it.callId == targetCallId }
            ?: throw IllegalStateException("Call already ended.")
          offerSdp = active.sdpOffer ?: throw IllegalStateException("Missing call SDP offer.")
          convId = active.conversationId
          name = active.contact?.displayName ?: name
          phone = active.contact?.phone ?: phone
          _callState.value = CallUiState(
            callId = targetCallId,
            conversationId = convId,
            callerName = name,
            callerPhone = phone,
            direction = "in",
            status = CallStatus.CONNECTING,
            sdpOffer = offerSdp,
            busy = true,
          )
        }

        val pc = createPeerConnection()
        pc.setRemoteDesc(SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        val answer = pc.createAnswerSuspend()
        pc.setLocalDesc(answer)
        withTimeoutOrNull(2000L) { iceGatheringDone?.await() }
        val answerSdp = pc.localDescription?.description ?: answer.description

        ApiClient.acceptCall(targetCallId, answerSdp)
        val connectedAt = System.currentTimeMillis()
        _callState.value = _callState.value?.copy(
          status = CallStatus.CONNECTED,
          connectedAtMs = connectedAt,
          busy = false,
        )
        CallRingService.startOngoing(appContext, targetCallId, convId, name, "Connected")
      } catch (e: Exception) {
        _callError.value = e.message ?: "Could not accept call."
        clearCall()
      }
    }
  }

  suspend fun rejectIncomingCall(context: Context = appContext, callIdOverride: String? = null) {
    val id = callIdOverride ?: _callState.value?.callId
    clearCall()
    CallRingService.stop(context)
    if (!id.isNullOrBlank() && id != "pending") {
      runCatching { ApiClient.rejectCall(id) }
    }
  }

  suspend fun endActiveCall(context: Context = appContext, callIdOverride: String? = null) {
    val id = callIdOverride ?: _callState.value?.callId
    clearCall()
    CallRingService.stop(context)
    if (!id.isNullOrBlank() && id != "pending") {
      runCatching { ApiClient.terminateCall(id) }
    }
  }

  fun toggleMute() {
    val current = _callState.value ?: return
    val next = !current.muted
    localAudioTrack?.setEnabled(!next)
    _callState.value = current.copy(muted = next)
  }

  fun toggleSpeaker() {
    val current = _callState.value ?: return
    val next = !current.speakerOn
    val am = appContext.getSystemService(AudioManager::class.java)
    @Suppress("DEPRECATION")
    am?.isSpeakerphoneOn = next
    _callState.value = current.copy(speakerOn = next)
  }
}
