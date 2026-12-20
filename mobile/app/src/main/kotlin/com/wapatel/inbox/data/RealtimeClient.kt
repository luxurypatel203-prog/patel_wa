package com.wapatel.inbox.data

import com.google.gson.Gson
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

sealed class RealtimeEvent {
  data class MessageSaved(val message: MessageDto, val conversation: ConversationDto?) : RealtimeEvent()
  data class MessageDeleted(val id: Long, val conversationId: Long, val conversation: ConversationDto?) : RealtimeEvent()
  data class ConversationUpdated(val conversation: ConversationDto) : RealtimeEvent()
  data class CallIncoming(val call: ActiveCallDto) : RealtimeEvent()
  data class CallAnswered(val callId: String, val sdpAnswer: String) : RealtimeEvent()
  data class CallAccepted(val callId: String) : RealtimeEvent()
  data class CallTerminated(val callId: String, val reason: String) : RealtimeEvent()
  data class CallStatus(val callId: String, val status: String) : RealtimeEvent()
  data object AuthRevoked : RealtimeEvent()
}

object RealtimeClient {
  private val gson = Gson()
  private var socket: Socket? = null
  private var activeToken: String? = null
  private var activeUrl: String? = null

  private val _connected = MutableStateFlow(false)
  val connected: StateFlow<Boolean> = _connected

  private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64)
  val events: SharedFlow<RealtimeEvent> = _events

  @Synchronized
  fun ensureConnected() {
    val token = Prefs.token
    if (token.isNullOrBlank()) {
      disconnect()
      return
    }
    val url = Prefs.serverUrl
    if (socket != null && activeToken == token && activeUrl == url) return

    disconnect()
    activeToken = token
    activeUrl = url

    val opts = IO.Options().apply {
      auth = mapOf("token" to token)
      transports = arrayOf("websocket", "polling")
      reconnection = true
      reconnectionAttempts = Int.MAX_VALUE
      reconnectionDelay = 1500
      reconnectionDelayMax = 5000
    }

    val s = IO.socket(url, opts)
    s.on(Socket.EVENT_CONNECT) { _connected.value = true }
    s.on(Socket.EVENT_DISCONNECT) { _connected.value = false }
    s.on(Socket.EVENT_CONNECT_ERROR) { args ->
      _connected.value = false
      val msg = (args.firstOrNull() as? Throwable)?.message ?: args.firstOrNull()?.toString().orEmpty()
      if (msg.contains("unauthorized", ignoreCase = true)) {
        notifyAuthRevoked()
      }
    }
    s.on("auth.logout") { notifyAuthRevoked() }

    s.on("message.saved") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      runCatching {
        val msgObj = obj.optJSONObject("message") ?: return@runCatching
        val convObj = obj.optJSONObject("conversation")
        val msg = gson.fromJson(msgObj.toString(), MessageDto::class.java)
        val conv = convObj?.let { gson.fromJson(it.toString(), ConversationDto::class.java) }
        _events.tryEmit(RealtimeEvent.MessageSaved(msg, conv))
      }
    }

    s.on("message.deleted") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      runCatching {
        val id = obj.optLong("id", 0L)
        val convId = obj.optLong("conversation_id", 0L)
        if (id > 0L && convId > 0L) {
          val convObj = obj.optJSONObject("conversation")
          val conv = convObj?.let { gson.fromJson(it.toString(), ConversationDto::class.java) }
          _events.tryEmit(RealtimeEvent.MessageDeleted(id, convId, conv))
        }
      }
    }

    s.on("conversation.updated") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      runCatching {
        val convObj = obj.optJSONObject("conversation") ?: return@runCatching
        val conv = gson.fromJson(convObj.toString(), ConversationDto::class.java)
        _events.tryEmit(RealtimeEvent.ConversationUpdated(conv))
      }
    }

    s.on("call.incoming") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      runCatching {
        val call = gson.fromJson(obj.toString(), ActiveCallDto::class.java)
        _events.tryEmit(RealtimeEvent.CallIncoming(call))
      }
    }

    s.on("call.answered") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      val callId = obj.optString("callId", "")
      val sdpAnswer = obj.optString("sdpAnswer", "")
      if (callId.isNotBlank() && sdpAnswer.isNotBlank()) {
        _events.tryEmit(RealtimeEvent.CallAnswered(callId, sdpAnswer))
      }
    }

    s.on("call.accepted") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      val callId = obj.optString("callId", "")
      if (callId.isNotBlank()) _events.tryEmit(RealtimeEvent.CallAccepted(callId))
    }

    s.on("call.terminated") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      val callId = obj.optString("callId", "")
      val reason = obj.optString("reason", "ENDED")
      if (callId.isNotBlank()) _events.tryEmit(RealtimeEvent.CallTerminated(callId, reason))
    }

    s.on("call.status") { args ->
      val obj = args.firstOrNull() as? JSONObject ?: return@on
      val callId = obj.optString("callId", "")
      val status = obj.optString("status", "")
      if (callId.isNotBlank()) _events.tryEmit(RealtimeEvent.CallStatus(callId, status))
    }

    socket = s
    s.connect()
  }

  @Synchronized
  fun forceReconnect() {
    val s = socket
    if (s == null) {
      ensureConnected()
      return
    }
    if (!s.connected()) {
      runCatching { s.connect() }
    }
  }

  @Synchronized
  fun disconnect() {
    socket?.off()
    socket?.disconnect()
    socket = null
    activeToken = null
    activeUrl = null
    _connected.value = false
  }

  fun notifyAuthRevoked() {
    Prefs.clearAuth()
    disconnect()
    _events.tryEmit(RealtimeEvent.AuthRevoked)
  }
}
