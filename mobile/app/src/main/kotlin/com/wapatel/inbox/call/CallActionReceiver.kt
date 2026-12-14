package com.wapatel.inbox.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wapatel.inbox.push.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CallActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val callId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ID)
    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        when (action) {
          ACTION_DECLINE_CALL -> WebRtcCallManager.rejectIncomingCall(context, callId)
          ACTION_END_CALL -> WebRtcCallManager.endActiveCall(context, callId)
        }
      } finally {
        pendingResult.finish()
      }
    }
  }

  companion object {
    const val ACTION_DECLINE_CALL = "com.wapatel.inbox.ACTION_DECLINE_CALL"
    const val ACTION_END_CALL = "com.wapatel.inbox.ACTION_END_CALL"
  }
}
