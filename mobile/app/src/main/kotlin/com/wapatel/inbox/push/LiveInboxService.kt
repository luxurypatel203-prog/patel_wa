package com.wapatel.inbox.push

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.wapatel.inbox.call.WebRtcCallManager
import com.wapatel.inbox.data.Prefs
import com.wapatel.inbox.data.RealtimeClient
import com.wapatel.inbox.data.RealtimeEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the Socket.io connection active in the background so incoming messages and calls
 * show notifications immediately even without Firebase (and while screen is locked).
 */
class LiveInboxService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var collectorJob: Job? = null
  private var statusJob: Job? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var networkCallback: ConnectivityManager.NetworkCallback? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    Prefs.init(this)
    acquireSocketWakeLock()
    registerNetworkWatcher()
  }

  private fun acquireSocketWakeLock() {
    runCatching {
      if (wakeLock?.isHeld == true) return
      val pm = getSystemService(PowerManager::class.java) ?: return
      wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wa_inbox:live_socket").apply {
        setReferenceCounted(false)
        acquire()
      }
    }
  }

  private fun registerNetworkWatcher() {
    if (networkCallback != null) return
    runCatching {
      val cm = getSystemService(ConnectivityManager::class.java) ?: return
      val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          RealtimeClient.forceReconnect()
        }
      }
      cm.registerDefaultNetworkCallback(cb)
      networkCallback = cb
    }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP || Prefs.token.isNullOrBlank()) {
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = NotificationHelper.buildLiveServiceNotification(this, RealtimeClient.connected.value)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NotificationHelper.LIVE_SERVICE_NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
      )
    } else {
      startForeground(NotificationHelper.LIVE_SERVICE_NOTIFICATION_ID, notification)
    }

    RealtimeClient.ensureConnected()
    startObserving()
    return START_STICKY
  }

  private fun startObserving() {
    if (collectorJob != null) return

    statusJob = scope.launch {
      val nm = getSystemService(NotificationManager::class.java)
      RealtimeClient.connected.collect { ok ->
        nm?.notify(
          NotificationHelper.LIVE_SERVICE_NOTIFICATION_ID,
          NotificationHelper.buildLiveServiceNotification(this@LiveInboxService, ok),
        )
      }
    }

    collectorJob = scope.launch {
      RealtimeClient.events.collect { ev ->
        when (ev) {
          is RealtimeEvent.MessageSaved -> {
            val m = ev.message
            if (m.direction == "in") {
              val alreadyViewing = Prefs.isAppForeground && Prefs.openConversationId == m.conversationId
              if (!alreadyViewing) {
                val sender = ev.conversation?.contact?.displayName
                  ?: ev.conversation?.contact?.phone
                  ?: "WhatsApp Customer"
                val text = m.body ?: m.fileName ?: "New ${m.type} message"
                NotificationHelper.showMessageNotification(this@LiveInboxService, m.conversationId, sender, text)
              }
            }
          }
          is RealtimeEvent.CallIncoming -> WebRtcCallManager.onSocketIncomingCall(ev.call)
          is RealtimeEvent.CallAnswered -> WebRtcCallManager.onSocketCallAnswered(ev.callId, ev.sdpAnswer)
          is RealtimeEvent.CallAccepted -> WebRtcCallManager.onSocketCallAccepted(ev.callId)
          is RealtimeEvent.CallTerminated -> WebRtcCallManager.onCallTerminated(ev.callId)
          is RealtimeEvent.CallStatus -> WebRtcCallManager.onCallStatus(ev.callId, ev.status)
          is RealtimeEvent.MessageDeleted -> {}
          is RealtimeEvent.ConversationUpdated -> {}
          is RealtimeEvent.AuthRevoked -> {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
          }
        }
      }
    }
  }

  override fun onDestroy() {
    runCatching {
      networkCallback?.let { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
    }
    networkCallback = null
    runCatching {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    }
    wakeLock = null
    collectorJob?.cancel()
    statusJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val ACTION_START = "com.wapatel.inbox.LIVE_START"
    private const val ACTION_STOP = "com.wapatel.inbox.LIVE_STOP"

    fun start(context: Context) {
      if (Prefs.token.isNullOrBlank()) return
      val i = Intent(context, LiveInboxService::class.java).apply { action = ACTION_START }
      runCatching { ContextCompat.startForegroundService(context, i) }
    }

    fun stop(context: Context) {
      runCatching {
        context.startService(Intent(context, LiveInboxService::class.java).apply { action = ACTION_STOP })
      }
    }
  }
}
