package com.wapatel.inbox

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wapatel.inbox.call.WebRtcCallManager
import com.wapatel.inbox.data.Prefs
import com.wapatel.inbox.data.RealtimeClient
import com.wapatel.inbox.push.LiveInboxService
import com.wapatel.inbox.push.NotificationHelper
import com.wapatel.inbox.ui.CallScreen
import com.wapatel.inbox.ui.ChatDetailScreen
import com.wapatel.inbox.ui.ChatListScreen
import com.wapatel.inbox.ui.InboxViewModel
import com.wapatel.inbox.ui.LoginScreen
import com.wapatel.inbox.ui.theme.WAInboxTheme

class MainActivity : ComponentActivity() {
  private val vm: InboxViewModel by viewModels()

  private var pendingIntentConvId = mutableStateOf<Long?>(null)
  private var pendingAnswerCallId = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    }
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.parseColor("#0B3B33")),
      navigationBarStyle = SystemBarStyle.light(AndroidColor.WHITE, AndroidColor.WHITE),
    )
    handleNotificationIntent(intent)

    setContent {
      WAInboxTheme {
        val snackbarHostState = remember { SnackbarHostState() }
        val user by vm.user.collectAsState()
        val checkingAuth by vm.checkingAuth.collectAsState()
        val loginBusy by vm.loginBusy.collectAsState()
        val loginError by vm.loginError.collectAsState()
        val conversations by vm.conversations.collectAsState()
        val totalConversations by vm.totalConversations.collectAsState()
        val hasMoreConversations by vm.hasMoreConversations.collectAsState()
        val loadingMoreConversations by vm.loadingMoreConversations.collectAsState()
        val unreadTotal by vm.unreadTotal.collectAsState()
        val filter by vm.filter.collectAsState()
        val search by vm.search.collectAsState()
        val activeConvId by vm.activeConversationId.collectAsState()
        val messagesByConv by vm.messagesByConv.collectAsState()
        val hasMoreMessagesByConv by vm.hasMoreMessagesByConv.collectAsState()
        val loadingOlderMessages by vm.loadingOlderMessages.collectAsState()
        val team by vm.team.collectAsState()
        val templates by vm.templates.collectAsState()
        val quickReplies by vm.quickReplies.collectAsState()
        val openTemplateSheet by vm.openTemplateSheet.collectAsState()
        val socketConnected by vm.socketConnected.collectAsState()
        val callState by vm.callState.collectAsState()
        val callError by vm.callError.collectAsState()
        val toast by vm.toast.collectAsState()

        var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
          val action = pendingMicAction
          pendingMicAction = null
          if (granted) action?.invoke() else vm.showToast("Microphone permission is needed for WhatsApp voice calls.")
        }

        fun runWithMic(block: () -> Unit) {
          val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
          if (granted) block() else {
            pendingMicAction = block
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
          }
        }

        LaunchedEffect(Unit) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
              notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
          }
        }

        LaunchedEffect(user?.id) {
          if (user != null) {
            requestLockScreenReliabilityPermissions()
          }
        }

        LaunchedEffect(user?.id, pendingIntentConvId.value) {
          val targetConv = pendingIntentConvId.value
          if (user != null && targetConv != null && targetConv > 0L) {
            pendingIntentConvId.value = null
            vm.openConversation(targetConv)
          }
        }

        LaunchedEffect(user?.id, pendingAnswerCallId.value) {
          val answerId = pendingAnswerCallId.value
          if (user != null && !answerId.isNullOrBlank()) {
            pendingAnswerCallId.value = null
            runWithMic { vm.acceptIncomingCall(answerId) }
          }
        }

        LaunchedEffect(toast, callError) {
          val msg = toast ?: callError
          if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearToast()
          }
        }

        Box(modifier = Modifier.fillMaxSize()) {
          when {
            checkingAuth -> {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
              }
            }
            user == null -> {
              LoginScreen(
                busy = loginBusy,
                error = loginError,
                onLogin = { url, email, pass -> vm.login(url, email, pass) },
              )
            }
            else -> {
              val activeConv = conversations.find { it.id == activeConvId }
              if (activeConv != null) {
                BackHandler { vm.closeConversation() }
                ChatDetailScreen(
                  conversation = activeConv,
                  messages = messagesByConv[activeConv.id].orEmpty(),
                  hasMoreMessages = hasMoreMessagesByConv[activeConv.id] == true,
                  loadingOlderMessages = loadingOlderMessages,
                  team = team,
                  templates = templates,
                  quickReplies = quickReplies,
                  callActive = callState != null,
                  openTemplateInitially = openTemplateSheet,
                  onClearInitialTemplate = { vm.setOpenTemplateSheet(false) },
                  onBack = { vm.closeConversation() },
                  onLoadOlder = { vm.loadOlderMessages(activeConv.id) },
                  onSendText = { txt, replyWa -> vm.sendText(activeConv.id, txt, replyWa) },
                  onDeleteMessage = { msgId, done -> vm.deleteMessage(activeConv.id, msgId, done) },
                  onSendNote = { vm.sendNote(activeConv.id, it) },
                  onSendFiles = { uris, cap, replyWa -> vm.sendFiles(activeConv.id, this@MainActivity, uris, cap, replyWa) },
                  onSendVoice = { file, mime, replyWa -> vm.sendVoice(activeConv.id, file, mime, replyWa) },
                  onSendLocation = { lat, lng, name, addr, replyWa, done ->
                    vm.sendLocation(activeConv.id, lat, lng, name, addr, replyWa, done)
                  },
                  onResolveLocation = { vm.resolveLocation(it) },
                  onSearchLocation = { q, lat, lng -> vm.searchLocation(q, lat, lng) },
                  onReverseLocation = { lat, lng -> vm.reverseLocation(lat, lng) },
                  onRunWithMic = { runWithMic(it) },
                  onShowToast = { vm.showToast(it) },
                  onSendTemplate = { tplId, params, done -> vm.sendTemplate(activeConv.id, tplId, params, done) },
                  onSyncTemplates = { vm.syncTemplates() },
                  onAssign = { assigneeId -> vm.updateConversation(activeConv.id, assignedUserId = assigneeId, updateAssignee = true) },
                  onStatusChange = { status -> vm.updateConversation(activeConv.id, status = status) },
                  onRequestCallPermission = { vm.requestCallPermission(activeConv.id) },
                  onStartCall = { runWithMic { vm.startOutgoingCall(activeConv) } },
                  onUpdateContact = { name, updName, labels, blocked ->
                    vm.updateContact(activeConv, name, updName, labels, blocked)
                  },
                  onAddContactNote = { vm.addContactNote(activeConv, it) },
                )
              } else {
                ChatListScreen(
                  user = user!!,
                  conversations = conversations,
                  totalConversations = totalConversations,
                  hasMoreConversations = hasMoreConversations,
                  loadingMoreConversations = loadingMoreConversations,
                  unreadTotal = unreadTotal,
                  filter = filter,
                  search = search,
                  socketConnected = socketConnected,
                  onFilterChange = { vm.setFilter(it) },
                  onSearchChange = { vm.setSearch(it) },
                  onRefresh = { vm.refreshConversations() },
                  onLoadMore = { vm.loadMoreConversations() },
                  onOpenChat = { vm.openConversation(it) },
                  onNewChat = { phone, name, done -> vm.startNewChat(phone, name, done) },
                  onLogout = { vm.logout() },
                  team = team,
                  onRefreshTeam = { vm.refreshTeam() },
                  onAdminAddUser = { name, email, pw, done -> vm.adminAddUser(name, email, pw, done) },
                  onAdminUpdateUser = { id, name, email, pw, done -> vm.adminUpdateUser(id, name, email, pw, onDone = done) },
                  onAdminToggleActive = { vm.adminToggleUserActive(it) },
                  onAdminLogoutDevices = { vm.adminLogoutUserDevices(it) },
                  onAdminDeleteUser = { vm.adminDeleteUser(it) },
                )
              }
            }
          }

          callState?.let { activeCall ->
            CallScreen(
              call = activeCall,
              onAccept = { runWithMic { vm.acceptIncomingCall() } },
              onReject = { vm.rejectIncomingCall() },
              onEnd = { vm.endActiveCall() },
              onToggleMute = { WebRtcCallManager.toggleMute() },
              onToggleSpeaker = { WebRtcCallManager.toggleSpeaker() },
            )
          }

          SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
              .padding(bottom = 12.dp),
          )
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    Prefs.isAppForeground = true
    if (!Prefs.token.isNullOrBlank()) {
      RealtimeClient.ensureConnected()
      LiveInboxService.start(this)
      vm.refreshConversations()
    }
  }

  override fun onStop() {
    Prefs.isAppForeground = false
    super.onStop()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleNotificationIntent(intent)
  }

  private fun handleNotificationIntent(intent: Intent?) {
    if (intent == null) return
    val convId = intent.getLongExtra(NotificationHelper.EXTRA_CONVERSATION_ID, 0L)
    if (convId > 0L) pendingIntentConvId.value = convId
    val answer = intent.getBooleanExtra(NotificationHelper.EXTRA_ANSWER_CALL, false)
    val callId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ID)
    if (answer && !callId.isNullOrBlank()) {
      pendingAnswerCallId.value = callId
    }
  }

  @SuppressLint("BatteryLife")
  private fun requestLockScreenReliabilityPermissions() {
    val pm = getSystemService(PowerManager::class.java)
    if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName) && !Prefs.promptedBattery) {
      Prefs.promptedBattery = true
      runCatching {
        startActivity(
          Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName"),
          ),
        )
      }
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val nm = getSystemService(NotificationManager::class.java)
      if (nm != null && !nm.canUseFullScreenIntent() && !Prefs.promptedFullScreen) {
        Prefs.promptedFullScreen = true
        runCatching {
          startActivity(
            Intent(
              Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
              Uri.parse("package:$packageName"),
            ),
          )
        }
      }
    }
  }
}
