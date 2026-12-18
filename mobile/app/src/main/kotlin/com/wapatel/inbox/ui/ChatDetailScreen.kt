package com.wapatel.inbox.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PermPhoneMsg
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Topic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.wapatel.inbox.data.ConversationDto
import com.wapatel.inbox.data.MessageDto
import com.wapatel.inbox.data.PlaceSuggestionDto
import com.wapatel.inbox.data.QuickReplyDto
import com.wapatel.inbox.data.QuotedMessageDto
import com.wapatel.inbox.data.ResolvedLocationDto
import com.wapatel.inbox.data.TemplateDto
import com.wapatel.inbox.data.UserDto
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan
import com.wapatel.inbox.ui.theme.WaAccent
import com.wapatel.inbox.ui.theme.WaAccentBright
import com.wapatel.inbox.ui.theme.WaBg
import com.wapatel.inbox.ui.theme.WaMuted
import com.wapatel.inbox.ui.theme.WaNoteBg
import com.wapatel.inbox.ui.theme.WaNoteText
import com.wapatel.inbox.ui.theme.WaOutBubble
import com.wapatel.inbox.ui.theme.WaRail
import com.wapatel.inbox.ui.theme.WaWallpaper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LABEL_OPTIONS = listOf("New Lead", "Hot", "Quoted", "Booked", "Paid", "Support")
private val URL_REGEX = Regex("(https?://\\S+)")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
  conversation: ConversationDto,
  messages: List<MessageDto>,
  hasMoreMessages: Boolean,
  loadingOlderMessages: Boolean,
  team: List<UserDto>,
  templates: List<TemplateDto>,
  quickReplies: List<QuickReplyDto>,
  callActive: Boolean,
  openTemplateInitially: Boolean,
  onClearInitialTemplate: () -> Unit,
  onBack: () -> Unit,
  onLoadOlder: () -> Unit,
  onSendText: (String, String?) -> Unit,
  onDeleteMessage: (Long, () -> Unit) -> Unit,
  onSendNote: (String) -> Unit,
  onSendFiles: (List<Uri>, String?, String?) -> Unit,
  onSendVoice: (File, String, String?) -> Unit,
  onSendLocation: (Double, Double, String?, String?, String?, () -> Unit) -> Unit,
  onResolveLocation: suspend (String) -> ResolvedLocationDto,
  onSearchLocation: suspend (String, Double?, Double?) -> List<PlaceSuggestionDto>,
  onReverseLocation: suspend (Double, Double) -> PlaceSuggestionDto,
  onRunWithMic: (() -> Unit) -> Unit,
  onShowToast: (String) -> Unit,
  onSendTemplate: (Long, List<String>, () -> Unit) -> Unit,
  onSyncTemplates: () -> Unit,
  onAssign: (Long?) -> Unit,
  onStatusChange: (String) -> Unit,
  onRequestCallPermission: () -> Unit,
  onStartCall: () -> Unit,
  onUpdateContact: (name: String?, updateName: Boolean, labels: List<String>?, blocked: Boolean?) -> Unit,
  onAddContactNote: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()
  var text by remember(conversation.id) { mutableStateOf("") }
  var noteMode by remember(conversation.id) { mutableStateOf(false) }
  var replyTo by remember(conversation.id) { mutableStateOf<MessageDto?>(null) }
  var deleteTarget by remember(conversation.id) { mutableStateOf<MessageDto?>(null) }
  var showLocationDialog by remember { mutableStateOf(false) }
  var showMenu by remember { mutableStateOf(false) }
  var showAssignDialog by remember { mutableStateOf(false) }
  var showContactSheet by remember { mutableStateOf(false) }
  var showTemplateDialog by remember { mutableStateOf(openTemplateInitially) }

  // Voice note recorder state
  var isRecording by remember(conversation.id) { mutableStateOf(false) }
  var recSeconds by remember(conversation.id) { mutableIntStateOf(0) }
  var activeRecorder by remember(conversation.id) { mutableStateOf<MediaRecorder?>(null) }
  var activeRecFile by remember(conversation.id) { mutableStateOf<File?>(null) }
  var activeRecMime by remember(conversation.id) { mutableStateOf("audio/ogg") }

  LaunchedEffect(isRecording) {
    if (!isRecording) return@LaunchedEffect
    recSeconds = 0
    while (isRecording) {
      delay(1000)
      recSeconds++
    }
  }

  fun cancelVoiceRecording() {
    runCatching { activeRecorder?.stop() }
    runCatching { activeRecorder?.release() }
    activeRecorder = null
    runCatching { activeRecFile?.delete() }
    activeRecFile = null
    isRecording = false
    recSeconds = 0
  }

  fun startVoiceRecording() {
    if (isRecording) return
    runCatching {
      val useOgg = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
      val ext = if (useOgg) "ogg" else "m4a"
      val mime = if (useOgg) "audio/ogg" else "audio/mp4"
      val outFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.$ext")
      val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION")
        MediaRecorder()
      }
      recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
      if (useOgg) {
        recorder.setOutputFormat(MediaRecorder.OutputFormat.OGG)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
      } else {
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
      }
      recorder.setAudioChannels(1)
      recorder.setAudioSamplingRate(48000)
      recorder.setAudioEncodingBitRate(32000)
      recorder.setOutputFile(outFile.absolutePath)
      recorder.prepare()
      recorder.start()
      activeRecorder = recorder
      activeRecFile = outFile
      activeRecMime = mime
      isRecording = true
    }.onFailure { e ->
      cancelVoiceRecording()
      onShowToast(e.message ?: "Could not start voice recording")
    }
  }

  fun sendVoiceRecording() {
    val recorder = activeRecorder
    val file = activeRecFile
    val mime = activeRecMime
    val replyWa = replyTo?.waMessageId
    activeRecorder = null
    activeRecFile = null
    isRecording = false
    recSeconds = 0
    if (recorder == null || file == null) return
    val stoppedOk = runCatching { recorder.stop() }.isSuccess
    runCatching { recorder.release() }
    if (!stoppedOk || !file.exists() || file.length() < 256L) {
      runCatching { file.delete() }
      onShowToast("Hold/record a bit longer to send a voice note.")
      return
    }
    replyTo = null
    onSendVoice(file, mime, replyWa)
  }

  DisposableEffect(conversation.id) {
    onDispose {
      runCatching { activeRecorder?.stop() }
      runCatching { activeRecorder?.release() }
      runCatching { activeRecFile?.delete() }
    }
  }

  LaunchedEffect(openTemplateInitially) {
    if (openTemplateInitially) {
      showTemplateDialog = true
      onClearInitialTemplate()
    }
  }

  var prevFirstId by remember(conversation.id) { mutableStateOf<Long?>(null) }
  var prevLastId by remember(conversation.id) { mutableStateOf<Long?>(null) }
  var prevSize by remember(conversation.id) { mutableStateOf(0) }
  var prevHasMore by remember(conversation.id) { mutableStateOf(false) }

  LaunchedEffect(messages, hasMoreMessages) {
    val firstId = messages.firstOrNull()?.id
    val lastId = messages.lastOrNull()?.id
    val headerCount = if (hasMoreMessages) 1 else 0
    when {
      messages.isEmpty() -> Unit
      prevSize == 0 -> {
        listState.scrollToItem(messages.size - 1 + headerCount)
      }
      firstId != null && prevFirstId != null && firstId != prevFirstId && lastId == prevLastId && messages.size > prevSize -> {
        val added = messages.size - prevSize
        val headerDelta = headerCount - (if (prevHasMore) 1 else 0)
        val targetIdx = (listState.firstVisibleItemIndex + added + headerDelta).coerceAtLeast(0)
        listState.scrollToItem(targetIdx, listState.firstVisibleItemScrollOffset)
      }
      lastId != null && lastId != prevLastId -> {
        listState.scrollToItem(messages.size - 1 + headerCount)
      }
    }
    prevFirstId = firstId
    prevLastId = lastId
    prevSize = messages.size
    prevHasMore = hasMoreMessages
  }

  val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
    if (uris.isNotEmpty()) {
      onSendFiles(uris, text.takeIf { it.isNotBlank() }, replyTo?.waMessageId)
      text = ""
      replyTo = null
    }
  }

  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
    if (uris.isNotEmpty()) {
      onSendFiles(uris, text.takeIf { it.isNotBlank() }, replyTo?.waMessageId)
      text = ""
      replyTo = null
    }
  }

  val windowRemaining = remember(conversation.windowExpiresAt) { computeWindowLeft(conversation.windowExpiresAt) }
  val canFreeForm = conversation.windowOpen && windowRemaining != null
  val (avBg, avFg) = remember(conversation.contact.id) { avatarPalette(conversation.contact.id) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(WaWallpaper),
  ) {
    // Official WhatsApp style dark teal header including status bar
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(WaRail)
        .windowInsetsPadding(WindowInsets.statusBars),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(60.dp)
          .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }

        Row(
          modifier = Modifier
            .weight(1f)
            .clickable { showContactSheet = true }
            .padding(vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .size(38.dp)
              .background(avBg, CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Text(initialsOf(conversation.contact.displayName), color = avFg, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          }
          Spacer(Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = conversation.contact.displayName,
              color = Color.White,
              fontWeight = FontWeight.SemiBold,
              fontSize = 16.5.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = conversation.contact.phone,
              color = Color(0xFFB7D4CE),
              fontSize = 12.sp,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        IconButton(onClick = onStartCall, enabled = !callActive, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Default.Call, contentDescription = "Call customer", tint = Color.White)
        }
        Box {
          IconButton(onClick = { showMenu = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
          }
          DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(text = { Text("Contact info & notes") }, onClick = { showMenu = false; showContactSheet = true })
            DropdownMenuItem(text = { Text("Send template") }, onClick = { showMenu = false; showTemplateDialog = true })
            if (canFreeForm) {
              DropdownMenuItem(text = { Text("Ask call permission") }, onClick = { showMenu = false; onRequestCallPermission() })
            }
            DropdownMenuItem(text = { Text("Assign to staff") }, onClick = { showMenu = false; showAssignDialog = true })
            val nextStatus = if (conversation.status == "resolved") "open" else "resolved"
            DropdownMenuItem(
              text = { Text(if (conversation.status == "resolved") "Reopen chat" else "Mark resolved") },
              onClick = { showMenu = false; onStatusChange(nextStatus) },
            )
          }
        }
      }
    }

    // Slim 24h window + assignee status bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(if (windowRemaining != null) WaNoteBg else Color(0xFFE9EDEF))
        .padding(horizontal = 12.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(
          Icons.Default.Schedule,
          contentDescription = null,
          modifier = Modifier.size(14.dp),
          tint = if (windowRemaining != null) WaNoteText else WaMuted,
        )
        Text(
          text = if (windowRemaining != null) "Reply window: $windowRemaining left" else "24h window closed · Template only",
          fontSize = 11.5.sp,
          fontWeight = FontWeight.Medium,
          color = if (windowRemaining != null) WaNoteText else Color(0xFF3B4A54),
        )
      }
      Text(
        text = conversation.assignee?.name ?: "Unassigned",
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = WaMuted,
      )
    }

    // Chat messages thread
    LazyColumn(
      state = listState,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (hasMoreMessages) {
        item(key = "load_older_messages") {
          Box(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
            TextButton(onClick = onLoadOlder, enabled = !loadingOlderMessages) {
              Text(if (loadingOlderMessages) "Loading older messages..." else "Load older messages")
            }
          }
        }
      }
      itemsIndexed(messages, key = { _, m -> m.id }) { idx, m ->
        val day = formatDayPill(m.createdAt)
        val prevDay = if (idx > 0) formatDayPill(messages[idx - 1].createdAt) else ""
        if (day.isNotEmpty() && day != prevDay) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
          ) {
            Surface(
              color = Color.White,
              shape = RoundedCornerShape(8.dp),
              shadowElevation = 1.dp,
            ) {
              Text(
                text = day,
                fontSize = 11.5.sp,
                color = WaMuted,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
              )
            }
          }
        }
        val quoted = m.replyTo ?: m.replyToWaId?.let { targetWa ->
          messages.find { it.waMessageId == targetWa }?.let { orig ->
            QuotedMessageDto(
              id = orig.id,
              waMessageId = orig.waMessageId,
              direction = orig.direction,
              type = orig.type,
              body = orig.body,
              fileName = orig.fileName,
              mediaUrl = orig.mediaUrl,
              sender = orig.user?.name,
            )
          }
        }
        MessageBubble(
          m = m,
          quoted = quoted,
          contactName = conversation.contact.displayName,
          canReply = canFreeForm && !m.waMessageId.isNullOrBlank() && m.waMessageId.startsWith("wamid."),
          onReply = {
            noteMode = false
            replyTo = m
          },
          onDelete = { deleteTarget = m },
          onJumpQuoted = { targetId ->
            val targetIdx = messages.indexOfFirst { it.id == targetId }
            if (targetIdx >= 0) {
              val offset = if (hasMoreMessages) 1 else 0
              scope.launch { listState.animateScrollToItem(targetIdx + offset) }
            }
          },
          onOpenUrl = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
          },
        )
      }
    }

    // Bottom composer pinned cleanly above keyboard / navigation bar
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(WaWallpaper)
        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      val currentReply = replyTo
      if (currentReply != null && canFreeForm && !noteMode) {
        Surface(
          color = Color.White,
          shape = RoundedCornerShape(12.dp),
          shadowElevation = 1.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .width(4.dp)
                .height(50.dp)
                .background(WaAccentBright, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)),
            )
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
              Text(
                text = "Replying to ${if (currentReply.direction == "out") currentReply.user?.name ?: "You" else conversation.contact.displayName}",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = WaAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = quotedPreviewText(currentReply.type, currentReply.body, currentReply.fileName),
                fontSize = 12.5.sp,
                color = WaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if ((currentReply.type == "image" || currentReply.type == "sticker") && !currentReply.mediaUrl.isNullOrBlank()) {
              AsyncImage(
                model = currentReply.mediaUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(6.dp)),
              )
            }
            IconButton(onClick = { replyTo = null }, modifier = Modifier.size(34.dp)) {
              Icon(Icons.Default.Close, contentDescription = "Cancel reply", tint = WaMuted, modifier = Modifier.size(18.dp))
            }
          }
        }
      }

      if (quickReplies.isNotEmpty() && canFreeForm && !noteMode && !isRecording) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          quickReplies.forEach { q ->
            Surface(
              color = Color.White,
              shape = RoundedCornerShape(16.dp),
              shadowElevation = 1.dp,
              modifier = Modifier.clickable { text = q.body },
            ) {
              Text(
                text = q.title,
                fontSize = 12.sp,
                color = Color(0xFF3B4A54),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              )
            }
          }
        }
      }

      if (!canFreeForm && !noteMode) {
        Surface(
          color = Color.White,
          shape = RoundedCornerShape(14.dp),
          shadowElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text("24h window closed", fontSize = 13.sp, color = WaMuted, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { noteMode = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
              Text("Note", fontSize = 12.5.sp)
            }
            Button(
              onClick = { showTemplateDialog = true },
              colors = ButtonDefaults.buttonColors(containerColor = WaAccentBright),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
              Text("Template", fontSize = 12.5.sp)
            }
          }
        }
      } else if (isRecording) {
        Surface(
          color = Color.White,
          shape = RoundedCornerShape(24.dp),
          shadowElevation = 2.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            IconButton(onClick = { cancelVoiceRecording() }, modifier = Modifier.size(40.dp)) {
              Icon(Icons.Default.Delete, contentDescription = "Cancel recording", tint = Color(0xFFC0392B))
            }
            Box(
              modifier = Modifier
                .size(10.dp)
                .background(Color(0xFFE5484D), CircleShape),
            )
            Text(
              text = formatRecDuration(recSeconds),
              fontWeight = FontWeight.Bold,
              fontSize = 15.sp,
              color = Color(0xFF111B21),
            )
            Text(
              text = "Recording voice…",
              fontSize = 13.sp,
              color = WaMuted,
              modifier = Modifier.weight(1f),
            )
            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(WaAccentBright)
                .clickable { sendVoiceRecording() },
              contentAlignment = Alignment.Center,
            ) {
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice note", tint = Color.White, modifier = Modifier.size(20.dp))
            }
          }
        }
      } else {
        // WhatsApp-style pill input + circular green Send / Mic button
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.Bottom,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = if (noteMode) WaNoteBg else Color.White,
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 1.dp,
            modifier = Modifier.weight(1f),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(onClick = { noteMode = !noteMode }, modifier = Modifier.size(36.dp)) {
                Icon(
                  Icons.Default.EditNote,
                  contentDescription = "Internal note",
                  tint = if (noteMode) WaNoteText else WaMuted,
                  modifier = Modifier.size(21.dp),
                )
              }

              Box(
                modifier = Modifier
                  .weight(1f)
                  .padding(vertical = 9.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                if (text.isEmpty()) {
                  Text(
                    text = if (noteMode) "Internal note (team only)" else if (replyTo != null) "Reply..." else "Message",
                    color = WaMuted,
                    fontSize = 15.5.sp,
                  )
                }
                BasicTextField(
                  value = text,
                  onValueChange = { text = it },
                  textStyle = TextStyle(color = Color(0xFF111B21), fontSize = 15.5.sp),
                  cursorBrush = SolidColor(WaAccentBright),
                  maxLines = 4,
                  modifier = Modifier.fillMaxWidth(),
                )
              }

              if (!noteMode) {
                IconButton(onClick = { showLocationDialog = true }, modifier = Modifier.size(34.dp)) {
                  Icon(Icons.Default.LocationOn, contentDescription = "Send location", tint = WaMuted, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { showTemplateDialog = true }, modifier = Modifier.size(34.dp)) {
                  Icon(Icons.Default.Topic, contentDescription = "Templates", tint = WaMuted, modifier = Modifier.size(19.dp))
                }
                IconButton(
                  onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(Icons.Default.PhotoLibrary, contentDescription = "Select multiple photos", tint = WaMuted, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { filePicker.launch("*/*") }, modifier = Modifier.size(34.dp)) {
                  Icon(Icons.Default.AttachFile, contentDescription = "Attach files", tint = WaMuted, modifier = Modifier.size(19.dp))
                }
              }
            }
          }

          val showSendBtn = noteMode || text.isNotBlank()
          Box(
            modifier = Modifier
              .size(46.dp)
              .clip(CircleShape)
              .background(if (!noteMode || text.isNotBlank()) WaAccentBright else Color(0xFF9EB5AE))
              .clickable(enabled = !noteMode || text.isNotBlank()) {
                if (showSendBtn) {
                  val content = text
                  val replyWa = replyTo?.waMessageId
                  text = ""
                  if (noteMode) {
                    onSendNote(content)
                  } else {
                    replyTo = null
                    onSendText(content, replyWa)
                  }
                } else {
                  onRunWithMic { startVoiceRecording() }
                }
              },
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (showSendBtn) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
              contentDescription = if (showSendBtn) "Send" else "Record voice note",
              tint = Color.White,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }

  if (showLocationDialog) {
    SendLocationDialog(
      contactName = conversation.contact.displayName,
      onDismiss = { showLocationDialog = false },
      onResolveLink = onResolveLocation,
      onSearchPlace = onSearchLocation,
      onReverseGeocode = onReverseLocation,
      onSend = { lat, lng, name, address ->
        val replyWa = replyTo?.waMessageId
        onSendLocation(lat, lng, name, address, replyWa) {
          replyTo = null
          showLocationDialog = false
        }
      },
    )
  }

  deleteTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text("Delete message for me?") },
      text = {
        Text(
          "This will remove the message from your inbox panel and app. The customer's WhatsApp copy is not affected.",
          fontSize = 14.sp,
          color = WaMuted,
        )
      },
      confirmButton = {
        Button(
          onClick = {
            val id = target.id
            onDeleteMessage(id) {
              if (replyTo?.id == id) replyTo = null
              deleteTarget = null
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD93025)),
        ) { Text("Delete for me") }
      },
      dismissButton = {
        TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
      },
    )
  }

  if (showTemplateDialog) {
    TemplatePickerDialog(
      templates = templates,
      contactName = conversation.contact.displayName,
      onDismiss = { showTemplateDialog = false },
      onSync = onSyncTemplates,
      onSend = { tplId, params -> onSendTemplate(tplId, params) { showTemplateDialog = false } },
    )
  }

  if (showAssignDialog) {
    AlertDialog(
      onDismissRequest = { showAssignDialog = false },
      title = { Text("Assign chat") },
      text = {
        Column {
          TextButton(onClick = { onAssign(null); showAssignDialog = false }) { Text("Unassigned") }
          team.forEach { member ->
            TextButton(onClick = { onAssign(member.id); showAssignDialog = false }) {
              Text("${member.name} (${member.role})")
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showAssignDialog = false }) { Text("Close") } },
    )
  }

  if (showContactSheet) {
    ModalBottomSheet(onDismissRequest = { showContactSheet = false }) {
      ContactInfoSheet(
        conversation = conversation,
        onSaveName = { newName -> onUpdateContact(newName, true, null, null) },
        onToggleLabel = { lbl ->
          val cur = conversation.contact.labels
          val next = if (cur.contains(lbl)) cur - lbl else cur + lbl
          onUpdateContact(null, false, next, null)
        },
        onToggleBlock = { onUpdateContact(null, false, null, !conversation.contact.blocked) },
        onAddNote = onAddContactNote,
      )
    }
  }
}

@Composable
private fun MessageBubble(
  m: MessageDto,
  quoted: QuotedMessageDto?,
  contactName: String,
  canReply: Boolean,
  onReply: () -> Unit,
  onDelete: () -> Unit,
  onJumpQuoted: (Long) -> Unit,
  onOpenUrl: (String) -> Unit,
) {
  if (m.direction == "note") {
    Row(
      modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(color = WaNoteBg, shape = RoundedCornerShape(8.dp), shadowElevation = 1.dp) {
        Text(
          text = "Note (${m.user?.name ?: "staff"}): ${m.body.orEmpty()}",
          color = WaNoteText,
          fontSize = 12.sp,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
      }
      IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
        Icon(Icons.Default.Delete, contentDescription = "Delete for me", tint = WaMuted, modifier = Modifier.size(15.dp))
      }
    }
    return
  }

  val isOut = m.direction == "out"
  val shape = RoundedCornerShape(
    topStart = if (isOut) 10.dp else 0.dp,
    topEnd = if (isOut) 0.dp else 10.dp,
    bottomStart = 10.dp,
    bottomEnd = 10.dp,
  )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isOut) Arrangement.End else Arrangement.Start,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (isOut) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (canReply) {
          IconButton(onClick = onReply, modifier = Modifier.size(28.dp)) {
            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply / Tag", tint = WaMuted, modifier = Modifier.size(16.dp))
          }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Delete, contentDescription = "Delete for me", tint = WaMuted, modifier = Modifier.size(15.dp))
        }
      }
    }
    Surface(
      color = if (isOut) WaOutBubble else Color.White,
      shape = shape,
      shadowElevation = 1.dp,
      modifier = Modifier.widthIn(min = 96.dp, max = 285.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        if (isOut && m.user != null) {
          Text(m.user.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WaAccent)
        }
        if (m.type == "template") {
          Text("Template", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WaNoteText)
        }
        if (quoted != null) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 5.dp)
              .clip(RoundedCornerShape(7.dp))
              .background(if (isOut) Color(0x160B5E4C) else Color(0x100B141A))
              .clickable { onJumpQuoted(quoted.id) },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .width(3.5.dp)
                .height(42.dp)
                .background(WaAccent),
            )
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Text(
                text = if (quoted.direction == "out") quoted.sender ?: "You" else contactName,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = WaAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = quotedPreviewText(quoted.type, quoted.body, quoted.fileName),
                fontSize = 12.sp,
                color = WaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if ((quoted.type == "image" || quoted.type == "sticker") && !quoted.mediaUrl.isNullOrBlank()) {
              AsyncImage(
                model = quoted.mediaUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .padding(end = 4.dp)
                  .size(36.dp)
                  .clip(RoundedCornerShape(5.dp)),
              )
            }
          }
        }

        when {
          m.mediaPending -> Text("Downloading ${m.type}...", fontSize = 13.sp, color = WaMuted)
          m.type == "image" || m.type == "sticker" -> {
            if (!m.mediaUrl.isNullOrBlank()) {
              AsyncImage(
                model = m.mediaUrl,
                contentDescription = m.body ?: "Image",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(190.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { onOpenUrl(m.mediaUrl) },
              )
            }
            if (!m.body.isNullOrBlank()) {
              Spacer(Modifier.height(4.dp))
              LinkifiedText(m.body)
            }
          }
          m.type == "audio" -> {
            AudioMessagePlayer(url = m.mediaUrl, isVoice = m.voice)
          }
          m.type == "video" || m.type == "document" -> {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x12000000), RoundedCornerShape(8.dp))
                .clickable(enabled = !m.mediaUrl.isNullOrBlank()) { m.mediaUrl?.let(onOpenUrl) }
                .padding(8.dp),
            ) {
              Icon(Icons.Default.Description, contentDescription = null, tint = WaAccent)
              Text(
                text = m.fileName ?: m.type.replaceFirstChar { it.uppercase() },
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (!m.body.isNullOrBlank()) {
              Spacer(Modifier.height(4.dp))
              LinkifiedText(m.body)
            }
          }
          m.type == "location" -> {
            val loc = m.location
            val url = loc?.let { "https://maps.google.com/?q=${it.latitude},${it.longitude}" }
            val title = loc?.name?.takeIf { it.isNotBlank() } ?: m.body ?: "Shared location"
            val subtitle = loc?.address?.takeIf { it.isNotBlank() }
              ?: loc?.let { "%.5f, %.5f".format(it.latitude, it.longitude) }
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0x0E0B7A62))
                .clickable(enabled = url != null) { url?.let(onOpenUrl) },
            ) {
              if (loc != null) {
                val tileUrl = remember(loc.latitude, loc.longitude) {
                  locationMapTileUrl(loc.latitude, loc.longitude, 15)
                }
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .background(Color(0xFFE4ECE9)),
                  contentAlignment = Alignment.Center,
                ) {
                  AsyncImage(
                    model = tileUrl,
                    contentDescription = "Map preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                  )
                  Icon(
                    Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = Color(0xFFEA4335),
                    modifier = Modifier.size(34.dp),
                  )
                }
              }
              Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111B21))
                if (!subtitle.isNullOrBlank() && subtitle != title) {
                  Text(subtitle, fontSize = 12.sp, color = WaMuted)
                }
              }
            }
          }
          m.type == "call" || m.type == "call_permission" -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Default.Call, contentDescription = null, tint = WaAccentBright, modifier = Modifier.size(16.dp))
              Text(m.body ?: "Voice call", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
          }
          else -> LinkifiedText(m.body.orEmpty())
        }

        Spacer(Modifier.height(2.dp))
        Row(
          modifier = Modifier.align(Alignment.End),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(formatBubbleTime(m.createdAt), fontSize = 10.5.sp, color = WaMuted)
          if (isOut) {
            when (m.status) {
              "read" -> Icon(Icons.Default.DoneAll, contentDescription = "Read", tint = Color(0xFF0095F6), modifier = Modifier.size(14.dp))
              "delivered" -> Icon(Icons.Default.DoneAll, contentDescription = "Delivered", tint = WaMuted, modifier = Modifier.size(14.dp))
              "failed" -> Icon(Icons.Default.ErrorOutline, contentDescription = "Failed", tint = Color(0xFFE5484D), modifier = Modifier.size(14.dp))
              else -> Icon(Icons.Default.Done, contentDescription = "Sent", tint = WaMuted, modifier = Modifier.size(14.dp))
            }
          }
        }

        if (m.status == "failed" && !m.error.isNullOrBlank()) {
          Text(m.error, fontSize = 11.5.sp, color = Color(0xFFA11D33))
        }
      }
    }
    if (!isOut) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (canReply) {
          IconButton(onClick = onReply, modifier = Modifier.size(28.dp)) {
            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = "Reply / Tag", tint = WaMuted, modifier = Modifier.size(16.dp))
          }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
          Icon(Icons.Default.Delete, contentDescription = "Delete for me", tint = WaMuted, modifier = Modifier.size(15.dp))
        }
      }
    }
  }
}

@Composable
private fun AudioMessagePlayer(url: String?, isVoice: Boolean) {
  var playing by remember(url) { mutableStateOf(false) }
  var loading by remember(url) { mutableStateOf(false) }
  var positionMs by remember(url) { mutableIntStateOf(0) }
  var durationMs by remember(url) { mutableIntStateOf(0) }
  var player by remember(url) { mutableStateOf<MediaPlayer?>(null) }

  DisposableEffect(url) {
    onDispose {
      runCatching { player?.stop() }
      runCatching { player?.release() }
      player = null
    }
  }

  LaunchedEffect(playing, player) {
    while (playing && player != null) {
      runCatching {
        positionMs = player?.currentPosition ?: positionMs
        val d = player?.duration ?: 0
        if (d > 0) durationMs = d
      }
      delay(250)
    }
  }

  fun togglePlay() {
    if (url.isNullOrBlank()) return
    val current = player
    if (current != null) {
      if (playing) {
        runCatching { current.pause() }
        playing = false
      } else {
        runCatching { current.start() }
        playing = true
      }
      return
    }
    loading = true
    runCatching {
      val mp = MediaPlayer().apply {
        setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
        )
        setDataSource(url)
        setOnPreparedListener {
          loading = false
          durationMs = it.duration.coerceAtLeast(1)
          it.start()
          playing = true
        }
        setOnCompletionListener {
          playing = false
          positionMs = 0
          runCatching { it.seekTo(0) }
        }
        setOnErrorListener { _, _, _ ->
          loading = false
          playing = false
          true
        }
        prepareAsync()
      }
      player = mp
    }.onFailure {
      loading = false
      playing = false
    }
  }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp),
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(CircleShape)
        .background(WaAccentBright)
        .clickable(enabled = !url.isNullOrBlank() && !loading) { togglePlay() },
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
        contentDescription = if (playing) "Pause" else "Play",
        tint = Color.White,
        modifier = Modifier.size(20.dp),
      )
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
        color = WaAccent,
        trackColor = Color(0x240B7A62),
      )
      Text(
        text = when {
          loading -> "Loading voice note..."
          durationMs > 0 -> "${formatRecDuration(positionMs / 1000)} / ${formatRecDuration(durationMs / 1000)}"
          isVoice -> "Voice message"
          else -> "Audio message"
        },
        fontSize = 11.sp,
        color = WaMuted,
      )
    }
  }
}

private fun locationMapTileUrl(lat: Double, lng: Double, zoom: Int = 15): String {
  val n = 2.0.pow(zoom)
  val x = floor(((lng + 180.0) / 360.0) * n).toInt().coerceIn(0, n.toInt() - 1)
  val latRad = lat * PI / 180.0
  val y = floor(((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n).toInt().coerceIn(0, n.toInt() - 1)
  return "https://a.basemaps.cartocdn.com/rastertiles/voyager/$zoom/$x/$y@2x.png"
}

private fun buildLeafletMapHtml(initLat: Double, initLng: Double): String = """
<!doctype html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"/>
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
<style>
  html,body,#map{margin:0;padding:0;width:100%;height:100%;background:#E4ECE9;}
  .wa-pin{background:transparent;border:0;}
</style>
</head>
<body>
<div id="map"></div>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<script>
  var map = L.map('map', { zoomControl: true }).setView([$initLat, $initLng], 14);
  L.tileLayer('https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png', {
    subdomains: 'abcd', maxZoom: 19
  }).addTo(map);
  var pinIcon = L.divIcon({
    className: 'wa-pin',
    html: '<svg width="36" height="44" viewBox="0 0 36 44" fill="none"><ellipse cx="18" cy="40" rx="7" ry="3" fill="rgba(0,0,0,0.22)"/><path d="M18 2C9.716 2 3 8.716 3 17C3 27.5 18 40 18 40C18 40 33 27.5 33 17C33 8.716 26.284 2 18 2Z" fill="#EA4335" stroke="#FFFFFF" stroke-width="2.5"/><circle cx="18" cy="16.5" r="5.5" fill="#FFFFFF"/></svg>',
    iconSize: [36, 44], iconAnchor: [18, 40]
  });
  var marker = L.marker([$initLat, $initLng], { draggable: true, icon: pinIcon }).addTo(map);
  function notify(lat, lng) {
    if (window.AndroidMap && window.AndroidMap.onPinMoved) window.AndroidMap.onPinMoved(lat, lng);
  }
  marker.on('dragend', function() { var p = marker.getLatLng(); notify(p.lat, p.lng); });
  map.on('click', function(e) { marker.setLatLng(e.latlng); notify(e.latlng.lat, e.latlng.lng); });
  window.movePin = function(lat, lng, z) {
    marker.setLatLng([lat, lng]);
    map.setView([lat, lng], z || 16, { animate: true });
  };
</script>
</body>
</html>
""".trimIndent()

@SuppressLint("MissingPermission", "SetJavaScriptEnabled")
@Composable
private fun SendLocationDialog(
  contactName: String,
  onDismiss: () -> Unit,
  onResolveLink: suspend (String) -> ResolvedLocationDto,
  onSearchPlace: suspend (String, Double?, Double?) -> List<PlaceSuggestionDto>,
  onReverseGeocode: suspend (Double, Double) -> PlaceSuggestionDto,
  onSend: (lat: Double, lng: Double, name: String?, address: String?) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var query by remember { mutableStateOf("") }
  var results by remember { mutableStateOf<List<PlaceSuggestionDto>>(emptyList()) }
  var searching by remember { mutableStateOf(false) }

  var selLat by remember { mutableStateOf(26.9124) }
  var selLng by remember { mutableStateOf(75.7873) }
  var selName by remember { mutableStateOf("Jaipur") }
  var selAddress by remember { mutableStateOf("Tap on map or search a place") }
  var reversing by remember { mutableStateOf(false) }

  var gpsLat by remember { mutableStateOf<Double?>(null) }
  var gpsLng by remember { mutableStateOf<Double?>(null) }
  var gpsName by remember { mutableStateOf("Current location") }
  var gpsAddress by remember { mutableStateOf("") }
  var gpsAccuracy by remember { mutableIntStateOf(0) }
  var locating by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  fun moveWebViewPin(lat: Double, lng: Double, zoom: Int = 16) {
    webViewRef?.post {
      webViewRef?.evaluateJavascript("window.movePin && window.movePin($lat, $lng, $zoom);", null)
    }
  }

  fun reversePin(lat: Double, lng: Double, presetName: String? = null) {
    selLat = lat
    selLng = lng
    reversing = true
    scope.launch {
      try {
        val rev = onReverseGeocode(lat, lng)
        selName = presetName?.takeIf { it.isNotBlank() } ?: rev.name
        selAddress = rev.address.ifBlank { "%.5f, %.5f".format(lat, lng) }
      } catch (_: Exception) {
        selName = presetName?.takeIf { it.isNotBlank() } ?: "Selected location"
        selAddress = "%.5f, %.5f".format(lat, lng)
      } finally {
        reversing = false
      }
    }
  }

  fun handleGpsFix(lat: Double, lng: Double, acc: Int, autoSend: Boolean) {
    locating = false
    gpsLat = lat
    gpsLng = lng
    gpsAccuracy = acc
    selLat = lat
    selLng = lng
    moveWebViewPin(lat, lng, 16)
    scope.launch {
      val rev = runCatching { onReverseGeocode(lat, lng) }.getOrNull()
      val nm = rev?.name?.takeIf { it.isNotBlank() } ?: "Current location"
      val addr = rev?.address?.takeIf { it.isNotBlank() } ?: "%.5f, %.5f".format(lat, lng)
      gpsName = nm
      gpsAddress = addr
      selName = nm
      selAddress = addr
      if (autoSend && !sending) {
        sending = true
        onSend(lat, lng, nm, addr)
      }
    }
  }

  fun fetchGpsLocation(autoSend: Boolean) {
    error = null
    runCatching {
      val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
      val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
      val best = providers.mapNotNull { p -> runCatching { lm?.getLastKnownLocation(p) }.getOrNull() }
        .maxByOrNull { it.time }
      if (best != null) {
        handleGpsFix(best.latitude, best.longitude, best.accuracy.toInt(), autoSend)
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lm != null) {
        val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
        locating = true
        lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context)) { loc ->
          if (loc != null) {
            handleGpsFix(loc.latitude, loc.longitude, loc.accuracy.toInt(), autoSend)
          } else {
            locating = false
            error = "Could not get GPS fix. Turn on GPS or search a place."
          }
        }
      } else {
        error = "Turn on GPS or search/tap on the map."
      }
    }.onFailure {
      locating = false
      error = it.message ?: "Could not read GPS location."
    }
  }

  var pendingAutoSend by remember { mutableStateOf(false) }
  val locPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
    val ok = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    if (ok) fetchGpsLocation(pendingAutoSend) else error = "Location permission denied."
  }

  fun requestGps(autoSend: Boolean) {
    pendingAutoSend = autoSend
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (fine || coarse) fetchGpsLocation(autoSend)
    else locPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
  }

  // Quietly detect GPS if permission already granted
  LaunchedEffect(Unit) {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (fine || coarse) fetchGpsLocation(false)
  }

  // Debounced live place search
  LaunchedEffect(query) {
    val q = query.trim()
    if (q.length < 2) {
      results = emptyList()
      return@LaunchedEffect
    }
    delay(350)
    searching = true
    try {
      if (q.contains("http", ignoreCase = true) || Regex("^-?\\d+\\.\\d+\\s*,\\s*-?\\d+\\.\\d+$").matches(q)) {
        val resolved = onResolveLink(q)
        results = emptyList()
        moveWebViewPin(resolved.latitude, resolved.longitude, 16)
        reversePin(resolved.latitude, resolved.longitude, resolved.name)
      } else {
        results = onSearchPlace(q, selLat, selLng)
      }
    } catch (_: Exception) {
      results = emptyList()
    } finally {
      searching = false
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = Color.White,
      shape = RoundedCornerShape(16.dp),
      shadowElevation = 8.dp,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 20.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Official WhatsApp dark teal header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(WaRail)
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Send location · $contactName",
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
          }
        }

        // Search place / area / Maps link
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search place, area, or Maps link…", fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = WaMuted) },
            trailingIcon = {
              if (query.isNotEmpty()) {
                IconButton(onClick = { query = ""; results = emptyList() }) {
                  Icon(Icons.Default.Close, contentDescription = "Clear", tint = WaMuted, modifier = Modifier.size(18.dp))
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          )
          if (searching) {
            Text("Searching places...", fontSize = 11.5.sp, color = WaMuted, modifier = Modifier.padding(top = 4.dp, start = 4.dp))
          }
          if (results.isNotEmpty()) {
            Surface(
              color = Color.White,
              shape = RoundedCornerShape(10.dp),
              shadowElevation = 4.dp,
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            ) {
              Column {
                results.take(5).forEach { item ->
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable {
                        results = emptyList()
                        query = item.name
                        selLat = item.latitude
                        selLng = item.longitude
                        selName = item.name
                        selAddress = item.address.ifBlank { "%.5f, %.5f".format(item.latitude, item.longitude) }
                        moveWebViewPin(item.latitude, item.longitude, 16)
                      }
                      .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = WaAccent, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(item.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      if (item.address.isNotBlank()) {
                        Text(item.address, fontSize = 11.5.sp, color = WaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      }
                    }
                  }
                  HorizontalDivider(color = Color(0xFFF2F4F5))
                }
              }
            }
          }
        }

        // Interactive Leaflet Map
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFE4ECE9)),
        ) {
          AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
              WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = WebViewClient()
                addJavascriptInterface(
                  object {
                    @JavascriptInterface
                    fun onPinMoved(lat: Double, lng: Double) {
                      post {
                        results = emptyList()
                        reversePin(lat, lng)
                      }
                    }
                  },
                  "AndroidMap",
                )
                loadDataWithBaseURL("https://inbox.rpatellogistics.com", buildLeafletMapHtml(selLat, selLng), "text/html", "UTF-8", null)
                webViewRef = this
              }
            },
          )
          Surface(
            color = Color.White,
            shape = CircleShape,
            shadowElevation = 4.dp,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(10.dp)
              .size(40.dp)
              .clickable(enabled = !locating) { requestGps(false) },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Default.MyLocation, contentDescription = "My GPS location", tint = WaAccent, modifier = Modifier.size(20.dp))
            }
          }
        }

        if (!error.isNullOrBlank()) {
          Text(error!!, fontSize = 12.sp, color = Color(0xFFC0392B), modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        }

        // WhatsApp-style action rows
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            color = Color.White,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 1.dp,
            modifier = Modifier
              .fillMaxWidth()
              .clickable(enabled = !sending && !locating) {
                val gl = gpsLat
                val gn = gpsLng
                if (gl != null && gn != null) {
                  sending = true
                  onSend(gl, gn, gpsName, gpsAddress.ifBlank { null })
                } else {
                  requestGps(true)
                }
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                modifier = Modifier.size(38.dp).background(WaAccentBright, CircleShape),
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Default.MyLocation, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text("Send your current location", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111B21))
                Text(
                  text = when {
                    locating -> "Detecting GPS..."
                    gpsLat != null -> "Accurate to ${gpsAccuracy.coerceAtLeast(5)} m · $gpsName"
                    else -> "Tap to detect & send live GPS"
                  },
                  fontSize = 12.sp,
                  color = WaMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send current", tint = WaAccent, modifier = Modifier.size(18.dp))
            }
          }

          Surface(
            color = Color(0xFFF2FBF8),
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 1.dp,
            modifier = Modifier
              .fillMaxWidth()
              .clickable(enabled = !sending) {
                sending = true
                onSend(selLat, selLng, selName.takeIf { it.isNotBlank() }, selAddress.takeIf { it.isNotBlank() })
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                modifier = Modifier.size(38.dp).background(Color(0xFFEA4335), CircleShape),
                contentAlignment = Alignment.Center,
              ) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (reversing) "Finding address..." else selName.ifBlank { "Send this location" },
                  fontSize = 14.sp,
                  fontWeight = FontWeight.SemiBold,
                  color = Color(0xFF111B21),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = selAddress,
                  fontSize = 12.sp,
                  color = WaMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Button(
                onClick = {
                  sending = true
                  onSend(selLat, selLng, selName.takeIf { it.isNotBlank() }, selAddress.takeIf { it.isNotBlank() })
                },
                enabled = !sending,
                colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
              ) { Text(if (sending) "..." else "Send", fontSize = 13.sp) }
            }
          }
        }
      }
    }
  }
}

private fun quotedPreviewText(type: String, body: String?, fileName: String?): String = when (type) {
  "image" -> if (!body.isNullOrBlank()) "Photo: $body" else "Photo"
  "video" -> if (!body.isNullOrBlank()) "Video: $body" else "Video"
  "audio" -> "Voice message"
  "document" -> fileName ?: "Document"
  "sticker" -> "Sticker"
  "location" -> if (!body.isNullOrBlank()) "Location: $body" else "Location"
  else -> body.orEmpty().ifBlank { type }
}

private fun formatRecDuration(sec: Int): String {
  val m = sec / 60
  val s = sec % 60
  return "%d:%02d".format(m, s)
}

@Composable
private fun LinkifiedText(raw: String) {
  val annotated = remember(raw) {
    buildAnnotatedString {
      append(raw)
      URL_REGEX.findAll(raw).forEach { match ->
        addLink(
          LinkAnnotation.Url(
            url = match.value,
            styles = TextLinkStyles(
              style = SpanStyle(color = Color(0xFF027EB5), textDecoration = TextDecoration.Underline),
            ),
          ),
          start = match.range.first,
          end = match.range.last + 1,
        )
      }
    }
  }
  Text(text = annotated, fontSize = 14.5.sp, color = Color(0xFF111B21), lineHeight = 20.sp)
}

@Composable
private fun TemplatePickerDialog(
  templates: List<TemplateDto>,
  contactName: String,
  onDismiss: () -> Unit,
  onSync: () -> Unit,
  onSend: (templateId: Long, params: List<String>) -> Unit,
) {
  val approved = remember(templates) { templates.filter { it.status == null || it.status == "APPROVED" } }
  var selected by remember(approved) { mutableStateOf(approved.firstOrNull()) }
  val paramValues = remember(selected?.id) {
    mutableStateListOf<String>().apply { repeat(selected?.paramCount ?: 0) { add("") } }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("Template → $contactName", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = onSync) { Text("Sync Meta") }
      }
    },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (approved.isEmpty()) {
          Text("No approved templates yet. Tap 'Sync Meta' to fetch templates.", color = WaMuted, fontSize = 13.sp)
        } else {
          approved.forEach { t ->
            val active = selected?.id == t.id
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .background(if (active) Color(0xFFD8F3EA) else WaBg, RoundedCornerShape(8.dp))
                .clickable { selected = t }
                .padding(10.dp),
            ) {
              Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
              Text("${t.category ?: ""} · ${t.language}", fontSize = 11.5.sp, color = WaMuted)
            }
          }
          selected?.let { tpl ->
            HorizontalDivider()
            var preview = tpl.body
            paramValues.forEachIndexed { idx, v ->
              preview = preview.replace(Regex("\\{\\{\\s*${idx + 1}\\s*\\}\\}"), v.ifBlank { "{{${idx + 1}}}" })
            }
            Text(preview, fontSize = 13.sp, modifier = Modifier.background(WaOutBubble, RoundedCornerShape(8.dp)).padding(10.dp))
            paramValues.forEachIndexed { idx, v ->
              OutlinedTextField(
                value = v,
                onValueChange = { paramValues[idx] = it },
                label = { Text("Value for {{${idx + 1}}}") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      }
    },
    confirmButton = {
      val s = selected
      Button(
        onClick = { if (s != null) onSend(s.id, paramValues.toList()) },
        enabled = s != null && paramValues.none { it.isBlank() },
        colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
      ) { Text("Send") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
private fun ContactInfoSheet(
  conversation: ConversationDto,
  onSaveName: (String?) -> Unit,
  onToggleLabel: (String) -> Unit,
  onToggleBlock: () -> Unit,
  onAddNote: (String) -> Unit,
) {
  val ct = conversation.contact
  var name by remember(ct.id, ct.name) { mutableStateOf(ct.name.orEmpty()) }
  var noteText by remember { mutableStateOf("") }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .navigationBarsPadding()
      .padding(horizontal = 20.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text("Contact Info", fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Text(ct.phone, color = WaMuted, fontSize = 14.sp)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Customer Name") },
        singleLine = true,
        modifier = Modifier.weight(1f),
      )
      Button(
        onClick = { onSaveName(name.trim().ifBlank { null }) },
        colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
      ) { Text("Save") }
    }

    Text("Labels", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      LABEL_OPTIONS.forEach { lbl ->
        FilterChip(
          selected = ct.labels.contains(lbl),
          onClick = { onToggleLabel(lbl) },
          label = { Text(lbl, fontSize = 12.sp) },
        )
      }
    }

    Text("Internal Notes", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    ct.notes.orEmpty().forEach { n ->
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .background(WaNoteBg, RoundedCornerShape(8.dp))
          .padding(10.dp),
      ) {
        Text(n.body, fontSize = 13.5.sp)
        Text("${n.user ?: "Staff"} · ${formatListTime(n.createdAt)}", fontSize = 11.sp, color = WaMuted)
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedTextField(
        value = noteText,
        onValueChange = { noteText = it },
        label = { Text("Add customer note") },
        singleLine = true,
        modifier = Modifier.weight(1f),
      )
      Button(
        onClick = { onAddNote(noteText); noteText = "" },
        enabled = noteText.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
      ) { Text("Add") }
    }

    OutlinedButton(
      onClick = onToggleBlock,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(if (ct.blocked) "Unblock Contact" else "Block Contact", color = Color(0xFFC0392B))
    }
    Spacer(Modifier.height(16.dp))
  }
}

private val bubbleTimeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dayFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")

private fun formatBubbleTime(iso: String?): String {
  if (iso.isNullOrBlank()) return ""
  return runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(bubbleTimeFmt)
  }.getOrDefault("")
}

private fun formatDayPill(iso: String?): String {
  if (iso.isNullOrBlank()) return ""
  return runCatching {
    val zone = ZoneId.systemDefault()
    val date = Instant.parse(iso).atZone(zone).toLocalDate()
    val today = Instant.now().atZone(zone).toLocalDate()
    when (date) {
      today -> "Today"
      today.minusDays(1) -> "Yesterday"
      else -> date.format(dayFmt)
    }
  }.getOrDefault("")
}

private fun computeWindowLeft(expiresIso: String?): String? {
  if (expiresIso.isNullOrBlank()) return null
  return runCatching {
    val exp = Instant.parse(expiresIso)
    val diff = Duration.between(Instant.now(), exp)
    if (diff.isNegative || diff.isZero) null
    else {
      val h = diff.toHours()
      val m = diff.toMinutes() % 60
      "${h}h ${m}m"
    }
  }.getOrNull()
}
