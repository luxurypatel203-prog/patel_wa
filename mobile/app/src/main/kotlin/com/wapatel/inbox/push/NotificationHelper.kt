package com.wapatel.inbox.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.wapatel.inbox.MainActivity
import com.wapatel.inbox.R
import com.wapatel.inbox.call.CallActionReceiver

object NotificationHelper {
  const val CHANNEL_MESSAGES = "messages_v2"
  const val CHANNEL_INCOMING_CALL = "calls_ringing_v2"
  const val CHANNEL_ONGOING_CALL = "calls_active_v1"
  const val CHANNEL_LIVE_SERVICE = "live_connection_v1"
  const val CALL_NOTIFICATION_ID = 9001
  const val LIVE_SERVICE_NOTIFICATION_ID = 9000

  const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
  const val EXTRA_CALL_ID = "extra_call_id"
  const val EXTRA_ANSWER_CALL = "extra_answer_call"

  fun createChannels(context: Context) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return

    val msgChannel = NotificationChannel(
      CHANNEL_MESSAGES,
      "WhatsApp Messages",
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = "Alerts for new incoming customer WhatsApp messages"
      enableVibration(true)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      setSound(
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_NOTIFICATION)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build(),
      )
    }

    val ringChannel = NotificationChannel(
      CHANNEL_INCOMING_CALL,
      "Incoming WhatsApp Calls",
      NotificationManager.IMPORTANCE_HIGH,
    ).apply {
      description = "Full-screen ringing alerts for incoming WhatsApp voice calls"
      enableVibration(true)
      lockscreenVisibility = Notification.VISIBILITY_PUBLIC
      setBypassDnd(true)
      setSound(null, null) // CallRingService manages continuous ringtone cleanly
    }

    val ongoingChannel = NotificationChannel(
      CHANNEL_ONGOING_CALL,
      "Active Voice Call",
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = "Ongoing WhatsApp voice call status"
      setSound(null, null)
      enableVibration(false)
    }

    val liveChannel = NotificationChannel(
      CHANNEL_LIVE_SERVICE,
      "Live Connection",
      NotificationManager.IMPORTANCE_MIN,
    ).apply {
      description = "Keeps WhatsApp inbox connected for instant call and message alerts"
      setSound(null, null)
      enableVibration(false)
      setShowBadge(false)
    }

    nm.createNotificationChannel(msgChannel)
    nm.createNotificationChannel(ringChannel)
    nm.createNotificationChannel(ongoingChannel)
    nm.createNotificationChannel(liveChannel)
  }

  fun buildLiveServiceNotification(context: Context, connected: Boolean): Notification {
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
    val openPending = PendingIntent.getActivity(
      context,
      900,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(context, CHANNEL_LIVE_SERVICE)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle("WA Office Inbox")
      .setContentText(if (connected) "Connected · Listening for messages & calls" else "Reconnecting to WhatsApp inbox...")
      .setPriority(NotificationCompat.PRIORITY_MIN)
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openPending)
      .build()
  }

  fun showMessageNotification(
    context: Context,
    conversationId: Long,
    senderName: String,
    preview: String,
  ) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val intent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
    }
    val pending = PendingIntent.getActivity(
      context,
      conversationId.toInt(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(senderName.ifBlank { "New WhatsApp Message" })
      .setContentText(preview.ifBlank { "New message" })
      .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setAutoCancel(true)
      .setContentIntent(pending)
      .build()

    wakeScreenBriefly(context, 4000L)
    nm.notify(conversationId.toInt().coerceAtLeast(100), notification)
  }

  @Suppress("DEPRECATION")
  fun wakeScreenBriefly(context: Context, durationMs: Long = 10000L) {
    runCatching {
      val pm = context.getSystemService(PowerManager::class.java) ?: return
      if (!pm.isInteractive) {
        val wl = pm.newWakeLock(
          PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
          "wa_inbox:alert_wake",
        )
        wl.acquire(durationMs)
      }
    }
  }

  fun cancelMessageNotification(context: Context, conversationId: Long) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    nm.cancel(conversationId.toInt().coerceAtLeast(100))
  }

  fun buildIncomingCallNotification(
    context: Context,
    callId: String,
    conversationId: Long,
    callerName: String,
    callerPhone: String,
  ): Notification {
    val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
      putExtra(EXTRA_CALL_ID, callId)
    }
    val fullScreenPending = PendingIntent.getActivity(
      context,
      901,
      fullScreenIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val answerIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
      putExtra(EXTRA_CALL_ID, callId)
      putExtra(EXTRA_ANSWER_CALL, true)
    }
    val answerPending = PendingIntent.getActivity(
      context,
      902,
      answerIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val declineIntent = Intent(context, CallActionReceiver::class.java).apply {
      action = CallActionReceiver.ACTION_DECLINE_CALL
      putExtra(EXTRA_CALL_ID, callId)
    }
    val declinePending = PendingIntent.getBroadcast(
      context,
      903,
      declineIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val title = callerName.ifBlank { callerPhone.ifBlank { "WhatsApp Voice Call" } }
    val subtitle = if (callerPhone.isNotBlank() && callerPhone != title) "Incoming call · $callerPhone" else "Incoming WhatsApp voice call"

    return NotificationCompat.Builder(context, CHANNEL_INCOMING_CALL)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(title)
      .setContentText(subtitle)
      .setPriority(NotificationCompat.PRIORITY_MAX)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setOngoing(true)
      .setAutoCancel(false)
      .setFullScreenIntent(fullScreenPending, true)
      .setContentIntent(fullScreenPending)
      .addAction(0, "Decline", declinePending)
      .addAction(0, "Answer", answerPending)
      .build()
  }

  fun buildOngoingCallNotification(
    context: Context,
    callId: String,
    conversationId: Long,
    callerName: String,
    statusText: String,
  ): Notification {
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      putExtra(EXTRA_CONVERSATION_ID, conversationId)
    }
    val openPending = PendingIntent.getActivity(
      context,
      904,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val endIntent = Intent(context, CallActionReceiver::class.java).apply {
      action = CallActionReceiver.ACTION_END_CALL
      putExtra(EXTRA_CALL_ID, callId)
    }
    val endPending = PendingIntent.getBroadcast(
      context,
      905,
      endIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    return NotificationCompat.Builder(context, CHANNEL_ONGOING_CALL)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(callerName.ifBlank { "WhatsApp Voice Call" })
      .setContentText(statusText)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_CALL)
      .setOngoing(true)
      .setContentIntent(openPending)
      .addAction(0, "End Call", endPending)
      .build()
  }
}
