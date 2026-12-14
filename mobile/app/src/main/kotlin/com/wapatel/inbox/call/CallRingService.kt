package com.wapatel.inbox.call

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.wapatel.inbox.push.NotificationHelper

class CallRingService : Service() {
  private var ringtone: Ringtone? = null
  private var vibrator: Vibrator? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_START_RINGING -> {
        val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val convId = intent.getLongExtra(EXTRA_CONV_ID, 0L)
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val phone = intent.getStringExtra(EXTRA_PHONE).orEmpty()

        val notification = NotificationHelper.buildIncomingCallNotification(this, callId, convId, name, phone)
        startForegroundCompat(notification, withMic = false)
        startRinging()
      }
      ACTION_START_ONGOING -> {
        stopRinging()
        val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val convId = intent.getLongExtra(EXTRA_CONV_ID, 0L)
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val status = intent.getStringExtra(EXTRA_STATUS).orEmpty().ifBlank { "Voice call in progress" }

        val notification = NotificationHelper.buildOngoingCallNotification(this, callId, convId, name, status)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        startForegroundCompat(notification, withMic = hasMic)
      }
      ACTION_STOP -> {
        stopRinging()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
    }
    return START_NOT_STICKY
  }

  private fun startForegroundCompat(notification: android.app.Notification, withMic: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val type = if (withMic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
      } else {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      }
      startForeground(NotificationHelper.CALL_NOTIFICATION_ID, notification, type)
    } else {
      startForeground(NotificationHelper.CALL_NOTIFICATION_ID, notification)
    }
  }

  private fun startRinging() {
    if (ringtone == null) {
      val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
      ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
        audioAttributes = AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
      }
    }
    runCatching {
      if (ringtone?.isPlaying != true) ringtone?.play()
    }

    val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      getSystemService(VIBRATOR_SERVICE) as? Vibrator
    }
    vibrator = vib
    val pattern = longArrayOf(0, 700, 500, 700, 1100)
    runCatching {
      vib?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }
  }

  private fun stopRinging() {
    runCatching { ringtone?.stop() }
    ringtone = null
    runCatching { vibrator?.cancel() }
    vibrator = null
  }

  override fun onDestroy() {
    stopRinging()
    super.onDestroy()
  }

  companion object {
    const val ACTION_START_RINGING = "com.wapatel.inbox.call.START_RINGING"
    const val ACTION_START_ONGOING = "com.wapatel.inbox.call.START_ONGOING"
    const val ACTION_STOP = "com.wapatel.inbox.call.STOP"

    private const val EXTRA_CALL_ID = "call_id"
    private const val EXTRA_CONV_ID = "conv_id"
    private const val EXTRA_NAME = "name"
    private const val EXTRA_PHONE = "phone"
    private const val EXTRA_STATUS = "status"

    fun startRinging(context: Context, callId: String, convId: Long, name: String, phone: String) {
      val i = Intent(context, CallRingService::class.java).apply {
        action = ACTION_START_RINGING
        putExtra(EXTRA_CALL_ID, callId)
        putExtra(EXTRA_CONV_ID, convId)
        putExtra(EXTRA_NAME, name)
        putExtra(EXTRA_PHONE, phone)
      }
      ContextCompat.startForegroundService(context, i)
    }

    fun startOngoing(context: Context, callId: String, convId: Long, name: String, status: String) {
      val i = Intent(context, CallRingService::class.java).apply {
        action = ACTION_START_ONGOING
        putExtra(EXTRA_CALL_ID, callId)
        putExtra(EXTRA_CONV_ID, convId)
        putExtra(EXTRA_NAME, name)
        putExtra(EXTRA_STATUS, status)
      }
      ContextCompat.startForegroundService(context, i)
    }

    fun stop(context: Context) {
      runCatching {
        context.startService(Intent(context, CallRingService::class.java).apply { action = ACTION_STOP })
      }
    }
  }
}
