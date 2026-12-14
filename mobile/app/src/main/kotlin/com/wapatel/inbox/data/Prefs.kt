package com.wapatel.inbox.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson

object Prefs {
  const val DEFAULT_SERVER_URL = "https://wa.luxuryescortcallgirl.com"

  private const val PREF_NAME = "wa_inbox_prefs"
  private const val KEY_SERVER_URL = "server_url"
  private const val KEY_TOKEN = "auth_token"
  private const val KEY_USER = "user_json"
  private const val KEY_FCM_TOKEN = "fcm_token"
  private const val KEY_PROMPTED_BATTERY = "prompted_battery"
  private const val KEY_PROMPTED_FULLSCREEN = "prompted_fullscreen"

  private lateinit var prefs: SharedPreferences
  private val gson = Gson()

  @Volatile
  var openConversationId: Long? = null

  @Volatile
  var isAppForeground: Boolean = false

  fun init(context: Context) {
    if (!::prefs.isInitialized) {
      prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }
  }

  var serverUrl: String
    get() = (prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL).trimEnd('/')
    set(value) {
      val clean = value.trim().trimEnd('/').ifBlank { DEFAULT_SERVER_URL }
      prefs.edit().putString(KEY_SERVER_URL, clean).apply()
    }

  var token: String?
    get() = prefs.getString(KEY_TOKEN, null)
    set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

  var user: UserDto?
    get() {
      val raw = prefs.getString(KEY_USER, null) ?: return null
      return runCatching { gson.fromJson(raw, UserDto::class.java) }.getOrNull()
    }
    set(value) {
      if (value == null) prefs.edit().remove(KEY_USER).apply()
      else prefs.edit().putString(KEY_USER, gson.toJson(value)).apply()
    }

  var fcmToken: String?
    get() = prefs.getString(KEY_FCM_TOKEN, null)
    set(value) = prefs.edit().putString(KEY_FCM_TOKEN, value).apply()

  var promptedBattery: Boolean
    get() = prefs.getBoolean(KEY_PROMPTED_BATTERY, false)
    set(value) = prefs.edit().putBoolean(KEY_PROMPTED_BATTERY, value).apply()

  var promptedFullScreen: Boolean
    get() = prefs.getBoolean(KEY_PROMPTED_FULLSCREEN, false)
    set(value) = prefs.edit().putBoolean(KEY_PROMPTED_FULLSCREEN, value).apply()

  fun clearAuth() {
    prefs.edit().remove(KEY_TOKEN).remove(KEY_USER).apply()
  }
}
