package com.wapatel.inbox.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.messaging.FirebaseMessaging
import com.wapatel.inbox.call.WebRtcCallManager
import com.wapatel.inbox.data.ActiveCallDto
import com.wapatel.inbox.data.ApiClient
import com.wapatel.inbox.data.ConversationDto
import com.wapatel.inbox.data.MessageDto
import com.wapatel.inbox.data.PlaceSuggestionDto
import com.wapatel.inbox.data.Prefs
import com.wapatel.inbox.data.QuickReplyDto
import com.wapatel.inbox.data.RealtimeClient
import com.wapatel.inbox.data.RealtimeEvent
import com.wapatel.inbox.data.ResolvedLocationDto
import com.wapatel.inbox.data.TemplateDto
import com.wapatel.inbox.data.UserDto
import java.io.File
import com.wapatel.inbox.push.LiveInboxService
import com.wapatel.inbox.push.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InboxViewModel(app: Application) : AndroidViewModel(app) {

  private val _user = MutableStateFlow(Prefs.user)
  val user: StateFlow<UserDto?> = _user

  private val _checkingAuth = MutableStateFlow(!Prefs.token.isNullOrBlank())
  val checkingAuth: StateFlow<Boolean> = _checkingAuth

  private val _loginBusy = MutableStateFlow(false)
  val loginBusy: StateFlow<Boolean> = _loginBusy

  private val _loginError = MutableStateFlow<String?>(null)
  val loginError: StateFlow<String?> = _loginError

  private val _conversations = MutableStateFlow<List<ConversationDto>>(emptyList())
  val conversations: StateFlow<List<ConversationDto>> = _conversations

  private val _totalConversations = MutableStateFlow(0)
  val totalConversations: StateFlow<Int> = _totalConversations

  private val _hasMoreConversations = MutableStateFlow(false)
  val hasMoreConversations: StateFlow<Boolean> = _hasMoreConversations

  private val _loadingMoreConversations = MutableStateFlow(false)
  val loadingMoreConversations: StateFlow<Boolean> = _loadingMoreConversations

  private val _unreadTotal = MutableStateFlow(0)
  val unreadTotal: StateFlow<Int> = _unreadTotal

  private val _filter = MutableStateFlow("all")
  val filter: StateFlow<String> = _filter

  private val _search = MutableStateFlow("")
  val search: StateFlow<String> = _search

  private val _activeConversationId = MutableStateFlow<Long?>(null)
  val activeConversationId: StateFlow<Long?> = _activeConversationId

  private val _messagesByConv = MutableStateFlow<Map<Long, List<MessageDto>>>(emptyMap())
  val messagesByConv: StateFlow<Map<Long, List<MessageDto>>> = _messagesByConv

  private val _hasMoreMessagesByConv = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
  val hasMoreMessagesByConv: StateFlow<Map<Long, Boolean>> = _hasMoreMessagesByConv

  private val _loadingOlderMessages = MutableStateFlow(false)
  val loadingOlderMessages: StateFlow<Boolean> = _loadingOlderMessages

  private var convPage = 1

  private val _team = MutableStateFlow<List<UserDto>>(emptyList())
  val team: StateFlow<List<UserDto>> = _team

  private val _templates = MutableStateFlow<List<TemplateDto>>(emptyList())
  val templates: StateFlow<List<TemplateDto>> = _templates

  private val _quickReplies = MutableStateFlow<List<QuickReplyDto>>(emptyList())
  val quickReplies: StateFlow<List<QuickReplyDto>> = _quickReplies

  private val _toast = MutableStateFlow<String?>(null)
  val toast: StateFlow<String?> = _toast

  private val _openTemplateSheet = MutableStateFlow(false)
  val openTemplateSheet: StateFlow<Boolean> = _openTemplateSheet

  val socketConnected: StateFlow<Boolean> = RealtimeClient.connected
  val callState = WebRtcCallManager.callState
  val callError = WebRtcCallManager.callError

  private var searchJob: Job? = null

  init {
    viewModelScope.launch {
      RealtimeClient.events.collect { ev ->
        when (ev) {
          is RealtimeEvent.MessageSaved -> onMessageSaved(ev.message, ev.conversation)
          is RealtimeEvent.MessageDeleted -> onMessageDeleted(ev.conversationId, ev.id, ev.conversation)
          is RealtimeEvent.ConversationUpdated -> upsertConversation(ev.conversation)
          is RealtimeEvent.CallIncoming -> WebRtcCallManager.onSocketIncomingCall(ev.call)
          is RealtimeEvent.CallAnswered -> WebRtcCallManager.onSocketCallAnswered(ev.callId, ev.sdpAnswer)
          is RealtimeEvent.CallAccepted -> WebRtcCallManager.onSocketCallAccepted(ev.callId)
          is RealtimeEvent.CallTerminated -> WebRtcCallManager.onCallTerminated(ev.callId)
          is RealtimeEvent.CallStatus -> WebRtcCallManager.onCallStatus(ev.callId, ev.status)
          is RealtimeEvent.AuthRevoked -> onRemoteLogout()
        }
      }
    }
    if (!Prefs.token.isNullOrBlank()) {
      verifySession()
    } else {
      _checkingAuth.value = false
    }
  }

  private fun verifySession() {
    viewModelScope.launch {
      try {
        val me = ApiClient.me()
        Prefs.user = me
        _user.value = me
        onAuthenticated()
      } catch (_: Exception) {
        Prefs.clearAuth()
        _user.value = null
      } finally {
        _checkingAuth.value = false
      }
    }
  }

  fun login(serverUrl: String, email: String, password: String) {
    viewModelScope.launch {
      _loginBusy.value = true
      _loginError.value = null
      try {
        Prefs.serverUrl = serverUrl
        val res = ApiClient.login(email, password)
        Prefs.token = res.token
        Prefs.user = res.user
        _user.value = res.user
        onAuthenticated()
      } catch (e: Exception) {
        _loginError.value = e.message ?: "Login failed"
      } finally {
        _loginBusy.value = false
      }
    }
  }

  fun logout() {
    viewModelScope.launch {
      val fcm = Prefs.fcmToken
      if (!fcm.isNullOrBlank()) ApiClient.unregisterDevice(fcm)
      ApiClient.logout()
      clearSessionState()
    }
  }

  private fun onRemoteLogout() {
    val wasLoggedIn = _user.value != null
    clearSessionState()
    if (wasLoggedIn) {
      showToast("Logged out (signed in on another device or session ended)")
    }
  }

  private fun clearSessionState() {
    LiveInboxService.stop(getApplication())
    RealtimeClient.disconnect()
    Prefs.clearAuth()
    Prefs.openConversationId = null
    _user.value = null
    _activeConversationId.value = null
    _conversations.value = emptyList()
    _totalConversations.value = 0
    _hasMoreConversations.value = false
    _messagesByConv.value = emptyMap()
    _hasMoreMessagesByConv.value = emptyMap()
    convPage = 1
  }

  fun refreshTeam() {
    viewModelScope.launch {
      runCatching { _team.value = ApiClient.getTeam() }
        .onFailure { showToast(it.message) }
    }
  }

  fun adminAddUser(name: String, email: String, password: String, onDone: () -> Unit) {
    viewModelScope.launch {
      try {
        ApiClient.createUser(name, email, password)
        _team.value = ApiClient.getTeam()
        showToast("User added: ${email.trim().lowercase()}")
        onDone()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun adminUpdateUser(
    userId: Long,
    name: String,
    email: String,
    password: String?,
    isActive: Boolean? = null,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      try {
        val patch = mutableMapOf<String, Any?>(
          "name" to name.trim(),
          "email" to email.trim(),
        )
        if (!password.isNullOrBlank()) patch["password"] = password
        if (isActive != null) patch["is_active"] = isActive
        ApiClient.updateUser(userId, patch)
        _team.value = ApiClient.getTeam()
        showToast("Updated user ${email.trim().lowercase()}")
        onDone()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun adminToggleUserActive(target: UserDto) {
    viewModelScope.launch {
      try {
        ApiClient.updateUser(target.id, mapOf("is_active" to !target.isActive))
        _team.value = ApiClient.getTeam()
        showToast("${target.email} ${if (target.isActive) "disabled & logged out" else "enabled"}")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun adminLogoutUserDevices(target: UserDto) {
    viewModelScope.launch {
      try {
        ApiClient.logoutUserDevices(target.id)
        if (target.id == _user.value?.id) {
          onRemoteLogout()
        } else {
          _team.value = ApiClient.getTeam()
          showToast("Logged out all devices for ${target.email}")
        }
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun adminDeleteUser(target: UserDto) {
    viewModelScope.launch {
      try {
        ApiClient.deleteUser(target.id)
        _team.value = ApiClient.getTeam()
        showToast("Deleted user ${target.email}")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  private fun onAuthenticated() {
    RealtimeClient.ensureConnected()
    LiveInboxService.start(getApplication())
    syncFcmToken()
    loadInitialData()
    viewModelScope.launch { WebRtcCallManager.syncActiveCallsOnResume() }
  }

  @Suppress("DEPRECATION")
  fun syncFcmToken() {
    try {
      FirebaseMessaging.getInstance().token.addOnSuccessListener { fcm ->
        if (!fcm.isNullOrBlank()) {
          Prefs.fcmToken = fcm
          viewModelScope.launch {
            runCatching { ApiClient.registerDevice(fcm) }
          }
        }
      }
    } catch (_: Throwable) {
      // FirebaseApp may not be initialized if google-services.json is absent during local build
    }
  }

  private fun loadInitialData() {
    refreshConversations()
    viewModelScope.launch {
      runCatching { _team.value = ApiClient.getTeam() }
      runCatching { _templates.value = ApiClient.getTemplates() }
      runCatching { _quickReplies.value = ApiClient.getQuickReplies() }
    }
  }

  fun refreshConversations() {
    viewModelScope.launch {
      try {
        val res = ApiClient.getConversations(_filter.value, _search.value, page = 1)
        _conversations.value = res.data
        _unreadTotal.value = res.counts?.unread ?: 0
        _totalConversations.value = res.meta?.total ?: res.counts?.total ?: res.data.size
        _hasMoreConversations.value = res.meta?.hasMore == true
        convPage = 1
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun loadMoreConversations() {
    if (!_hasMoreConversations.value || _loadingMoreConversations.value) return
    viewModelScope.launch {
      _loadingMoreConversations.value = true
      try {
        val nextPage = convPage + 1
        val res = ApiClient.getConversations(_filter.value, _search.value, page = nextPage)
        val merged = (_conversations.value + res.data).distinctBy { it.id }
        _conversations.value = merged
        _totalConversations.value = res.meta?.total ?: res.counts?.total ?: merged.size
        _hasMoreConversations.value = res.meta?.hasMore == true
        convPage = nextPage
      } catch (e: Exception) {
        showToast(e.message)
      } finally {
        _loadingMoreConversations.value = false
      }
    }
  }

  fun setFilter(next: String) {
    _filter.value = next
    refreshConversations()
  }

  fun setSearch(query: String) {
    _search.value = query
    searchJob?.cancel()
    searchJob = viewModelScope.launch {
      delay(300)
      refreshConversations()
    }
  }

  fun openConversation(convId: Long) {
    _activeConversationId.value = convId
    Prefs.openConversationId = convId
    NotificationHelper.cancelMessageNotification(getApplication(), convId)
    viewModelScope.launch {
      try {
        val res = ApiClient.getMessagesResponse(convId)
        _messagesByConv.value = _messagesByConv.value + (convId to res.data)
        _hasMoreMessagesByConv.value = _hasMoreMessagesByConv.value + (convId to (res.meta?.hasMore == true))
        runCatching { ApiClient.markRead(convId) }
        _conversations.value = _conversations.value.map {
          if (it.id == convId) it.copy(unreadCount = 0) else it
        }
        val full = ApiClient.getConversation(convId)
        upsertConversation(full)
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun closeConversation() {
    _activeConversationId.value = null
    Prefs.openConversationId = null
  }

  fun loadOlderMessages(convId: Long) {
    if (_loadingOlderMessages.value) return
    val list = _messagesByConv.value[convId].orEmpty()
    val firstId = list.firstOrNull()?.id ?: return
    viewModelScope.launch {
      _loadingOlderMessages.value = true
      try {
        val res = ApiClient.getMessagesResponse(convId, beforeId = firstId)
        _hasMoreMessagesByConv.value = _hasMoreMessagesByConv.value + (convId to (res.meta?.hasMore == true))
        if (res.data.isNotEmpty()) {
          val merged = (res.data + _messagesByConv.value[convId].orEmpty()).distinctBy { it.id }
          _messagesByConv.value = _messagesByConv.value + (convId to merged)
        }
      } catch (e: Exception) {
        showToast(e.message)
      } finally {
        _loadingOlderMessages.value = false
      }
    }
  }

  fun sendText(convId: Long, text: String, replyToWaId: String? = null) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      try {
        val msg = ApiClient.sendText(convId, clean, replyToWaId)
        upsertMessage(msg)
        if (msg.status == "failed") showToast(msg.error ?: "Message failed")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun deleteMessage(convId: Long, messageId: Long, onDone: () -> Unit = {}) {
    viewModelScope.launch {
      try {
        val res = ApiClient.deleteMessage(convId, messageId)
        onMessageDeleted(convId, messageId, res.conversation)
        onDone()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun sendNote(convId: Long, note: String) {
    val clean = note.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      try {
        val msg = ApiClient.sendNote(convId, clean)
        upsertMessage(msg)
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun sendFiles(convId: Long, context: Context, uris: List<Uri>, caption: String?, replyToWaId: String? = null) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      if (uris.size > 1) showToast("Sending ${uris.size} files...")
      for ((index, uri) in uris.withIndex()) {
        try {
          val (bytes, name, mime) = withContext(Dispatchers.IO) {
            val cr = context.contentResolver
            val mimeType = cr.getType(uri) ?: "application/octet-stream"
            var fileName = "attachment"
            cr.query(uri, null, null, null, null)?.use { c ->
              val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
              if (idx >= 0 && c.moveToFirst()) fileName = c.getString(idx) ?: fileName
            }
            val data = cr.openInputStream(uri)?.use { it.readBytes() }
              ?: throw IllegalStateException("Cannot read selected file")
            Triple(data, fileName, mimeType)
          }
          val cap = if (index == 0) caption else null
          val rep = if (index == 0) replyToWaId else null
          val msg = ApiClient.sendFile(convId, bytes, name, mime, cap, replyToWaId = rep)
          upsertMessage(msg)
          if (msg.status == "failed") showToast(msg.error ?: "File upload failed")
        } catch (e: Exception) {
          showToast(e.message)
        }
      }
    }
  }

  fun sendVoice(convId: Long, file: File, mimeType: String, replyToWaId: String? = null) {
    viewModelScope.launch {
      try {
        val bytes = withContext(Dispatchers.IO) {
          try {
            if (!file.exists() || file.length() < 256L) throw IllegalStateException("Voice recording too short")
            file.readBytes()
          } finally {
            runCatching { file.delete() }
          }
        }
        val msg = ApiClient.sendFile(
          convId = convId,
          bytes = bytes,
          fileName = file.name,
          mimeType = mimeType,
          caption = null,
          replyToWaId = replyToWaId,
          voice = true,
        )
        upsertMessage(msg)
        if (msg.status == "failed") showToast(msg.error ?: "Voice note failed")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun sendLocation(
    convId: Long,
    latitude: Double,
    longitude: Double,
    name: String?,
    address: String?,
    replyToWaId: String? = null,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      try {
        val msg = ApiClient.sendLocation(convId, latitude, longitude, name, address, replyToWaId)
        upsertMessage(msg)
        if (msg.status == "failed") showToast(msg.error ?: "Location send failed")
        onDone()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  suspend fun resolveLocation(input: String): ResolvedLocationDto = ApiClient.resolveLocation(input)

  suspend fun searchLocation(query: String, lat: Double? = null, lng: Double? = null): List<PlaceSuggestionDto> =
    ApiClient.searchLocation(query, lat, lng)

  suspend fun reverseLocation(lat: Double, lng: Double): PlaceSuggestionDto =
    ApiClient.reverseLocation(lat, lng)

  fun sendTemplate(convId: Long, templateId: Long, params: List<String>, onDone: () -> Unit = {}) {
    viewModelScope.launch {
      try {
        val msg = ApiClient.sendTemplate(convId, templateId, params)
        upsertMessage(msg)
        if (msg.status == "failed") showToast(msg.error ?: "Template failed")
        onDone()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun syncTemplates() {
    viewModelScope.launch {
      try {
        _templates.value = ApiClient.syncTemplates()
        showToast("Templates synced from Meta")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun startNewChat(phone: String, name: String, onOpened: () -> Unit) {
    viewModelScope.launch {
      try {
        val conv = ApiClient.createConversation(phone, name)
        upsertConversation(conv)
        openConversation(conv.id)
        _openTemplateSheet.value = true
        onOpened()
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun setOpenTemplateSheet(open: Boolean) {
    _openTemplateSheet.value = open
  }

  fun updateConversation(convId: Long, assignedUserId: Long? = null, updateAssignee: Boolean = false, status: String? = null) {
    viewModelScope.launch {
      try {
        val patch = mutableMapOf<String, Any?>()
        if (updateAssignee) patch["assigned_user_id"] = assignedUserId
        if (status != null) patch["status"] = status
        val updated = ApiClient.updateConversation(convId, patch)
        upsertConversation(updated)
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun updateContact(conv: ConversationDto, name: String? = null, updateName: Boolean = false, labels: List<String>? = null, blocked: Boolean? = null) {
    viewModelScope.launch {
      try {
        val patch = mutableMapOf<String, Any?>()
        if (updateName) patch["name"] = name
        if (labels != null) patch["labels"] = labels
        if (blocked != null) patch["blocked"] = blocked
        val updatedContact = ApiClient.updateContact(conv.contact.id, patch)
        upsertConversation(conv.copy(contact = updatedContact))
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun addContactNote(conv: ConversationDto, body: String) {
    if (body.isBlank()) return
    viewModelScope.launch {
      try {
        val updatedContact = ApiClient.addContactNote(conv.contact.id, body.trim())
        upsertConversation(conv.copy(contact = updatedContact))
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun requestCallPermission(convId: Long) {
    viewModelScope.launch {
      try {
        val msg = ApiClient.requestCallPermission(convId)
        upsertMessage(msg)
        if (msg.status == "failed") showToast(msg.error ?: "Call permission request failed")
        else showToast("Call permission request sent to customer!")
      } catch (e: Exception) {
        showToast(e.message)
      }
    }
  }

  fun startOutgoingCall(conv: ConversationDto) {
    WebRtcCallManager.startOutgoingCall(conv)
  }

  fun acceptIncomingCall(callId: String? = null) {
    WebRtcCallManager.acceptIncomingCall(callId)
  }

  fun rejectIncomingCall() {
    viewModelScope.launch { WebRtcCallManager.rejectIncomingCall(getApplication()) }
  }

  fun endActiveCall() {
    viewModelScope.launch { WebRtcCallManager.endActiveCall(getApplication()) }
  }

  fun showToast(msg: String?) {
    if (msg.isNullOrBlank()) return
    _toast.value = msg
  }

  fun clearToast() {
    _toast.value = null
    WebRtcCallManager.clearError()
  }

  private fun upsertConversation(conv: ConversationDto) {
    val list = _conversations.value
    val old = list.find { it.id == conv.id }
    val merged = if (old != null) {
      conv.copy(
        unreadCount = if (_activeConversationId.value == conv.id) 0 else conv.unreadCount,
        contact = if (conv.contact.notes == null && old.contact.notes != null) conv.contact.copy(notes = old.contact.notes) else conv.contact,
      )
    } else {
      conv.copy(unreadCount = if (_activeConversationId.value == conv.id) 0 else conv.unreadCount)
    }
    _conversations.value = (listOf(merged) + list.filter { it.id != conv.id })
      .sortedByDescending { it.lastMessageAt ?: "" }
  }

  private fun upsertMessage(msg: MessageDto) {
    val map = _messagesByConv.value
    val list = map[msg.conversationId] ?: return
    val idx = list.indexOfFirst { it.id == msg.id }
    val next = if (idx >= 0) list.map { if (it.id == msg.id) msg else it } else list + msg
    _messagesByConv.value = map + (msg.conversationId to next)
  }

  private fun onMessageSaved(message: MessageDto, conversation: ConversationDto?) {
    upsertMessage(message)
    if (conversation != null) upsertConversation(conversation)
    if (message.direction == "in" && _activeConversationId.value == message.conversationId && Prefs.isAppForeground) {
      viewModelScope.launch { runCatching { ApiClient.markRead(message.conversationId) } }
    }
  }

  private fun onMessageDeleted(convId: Long, messageId: Long, conversation: ConversationDto?) {
    val map = _messagesByConv.value
    val list = map[convId]
    if (list != null) {
      _messagesByConv.value = map + (convId to list.filterNot { it.id == messageId })
    }
    if (conversation != null) upsertConversation(conversation)
  }
}
