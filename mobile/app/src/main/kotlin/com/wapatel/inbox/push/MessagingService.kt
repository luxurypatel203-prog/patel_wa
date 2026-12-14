package com.wapatel.inbox.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.wapatel.inbox.call.CallRingService
import com.wapatel.inbox.call.WebRtcCallManager
import com.wapatel.inbox.data.ApiClient
import com.wapatel.inbox.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MessagingService : FirebaseMessagingService() {

  @Suppress("DEPRECATION")
  @Deprecated("Deprecated in Java")
  override fun onNewToken(token: String) {
    super.onNewToken(token)
    Prefs.init(this)
    Prefs.fcmToken = token
    if (!Prefs.token.isNullOrBlank()) {
      CoroutineScope(Dispatchers.IO).launch {
        runCatching { ApiClient.registerDevice(token) }
      }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    super.onMessageReceived(message)
    Prefs.init(this)
    if (Prefs.token.isNullOrBlank()) return

    val data = message.data
    when (data["type"]) {
      "new_message" -> {
        val convId = data["conversationId"]?.toLongOrNull() ?: return
        val sender = data["senderName"].orEmpty()
        val preview = data["preview"].orEmpty()
        val alreadyViewing = Prefs.isAppForeground && Prefs.openConversationId == convId
        if (!alreadyViewing) {
          NotificationHelper.showMessageNotification(this, convId, sender, preview)
        }
      }
      "incoming_call" -> {
        val callId = data["callId"] ?: return
        val convId = data["conversationId"]?.toLongOrNull() ?: 0L
        val callerName = data["callerName"].orEmpty()
        val callerPhone = data["callerPhone"].orEmpty()
        WebRtcCallManager.onFcmIncomingCall(callId, convId, callerName, callerPhone)
      }
      "call_ended" -> {
        val callId = data["callId"] ?: return
        WebRtcCallManager.onCallTerminated(callId)
        CallRingService.stop(this)
      }
    }
  }
}
