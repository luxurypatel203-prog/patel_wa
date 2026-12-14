package com.wapatel.inbox

import android.app.Application
import com.wapatel.inbox.call.WebRtcCallManager
import com.wapatel.inbox.data.Prefs
import com.wapatel.inbox.push.NotificationHelper

class WAInboxApp : Application() {
  override fun onCreate() {
    super.onCreate()
    Prefs.init(this)
    NotificationHelper.createChannels(this)
    WebRtcCallManager.init(this)
  }
}
