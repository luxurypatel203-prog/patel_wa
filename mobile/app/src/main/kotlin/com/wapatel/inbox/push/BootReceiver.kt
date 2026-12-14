package com.wapatel.inbox.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wapatel.inbox.data.Prefs

class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
      Prefs.init(context)
      if (!Prefs.token.isNullOrBlank()) {
        LiveInboxService.start(context)
      }
    }
  }
}
