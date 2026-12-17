package com.wapatel.inbox.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PermPhoneMsg
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import coil.compose.AsyncImage
import com.wapatel.inbox.data.ConversationDto
import com.wapatel.inbox.data.MessageDto
import com.wapatel.inbox.data.QuickReplyDto
import com.wapatel.inbox.data.TemplateDto
import com.wapatel.inbox.data.UserDto
import com.wapatel.inbox.ui.theme.WaAccent
import com.wapatel.inbox.ui.theme.WaAccentBright
import com.wapatel.inbox.ui.theme.WaBg
import com.wapatel.inbox.ui.theme.WaMuted
import com.wapatel.inbox.ui.theme.WaNoteBg
import com.wapatel.inbox.ui.theme.WaNoteText
import com.wapatel.inbox.ui.theme.WaOutBubble
import com.wapatel.inbox.ui.theme.WaRail
import com.wapatel.inbox.ui.theme.WaWallpaper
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
  onSendText: (String) -> Unit,
  onSendNote: (String) -> Unit,
  onSendFiles: (List<Uri>, String?) -> Unit,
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
  val listState = rememberLazyListState()
  var text by remember(conversation.id) { mutableStateOf("") }
  var noteMode by remember(conversation.id) { mutableStateOf(false) }
  var showMenu by remember { mutableStateOf(false) }
  var showAssignDialog by remember { mutableStateOf(false) }
  var showContactSheet by remember { mutableStateOf(false) }
  var showTemplateDialog by remember { mutableStateOf(openTemplateInitially) }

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
      onSendFiles(uris, text.takeIf { it.isNotBlank() })
      text = ""
    }
  }

  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
    if (uris.isNotEmpty()) {
      onSendFiles(uris, text.takeIf { it.isNotBlank() })
      text = ""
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
        if (canFreeForm) {
          IconButton(onClick = onRequestCallPermission, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.PermPhoneMsg, contentDescription = "Ask call permission", tint = Color.White)
          }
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
        MessageBubble(
          m = m,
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
      if (quickReplies.isNotEmpty() && canFreeForm && !noteMode) {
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
      } else {
        // WhatsApp-style pill input + circular green Send button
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
              IconButton(onClick = { noteMode = !noteMode }, modifier = Modifier.size(38.dp)) {
                Icon(
                  Icons.Default.EditNote,
                  contentDescription = "Internal note",
                  tint = if (noteMode) WaNoteText else WaMuted,
                  modifier = Modifier.size(22.dp),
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
                    text = if (noteMode) "Internal note (team only)" else "Message",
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
                IconButton(onClick = { showTemplateDialog = true }, modifier = Modifier.size(36.dp)) {
                  Icon(Icons.Default.Topic, contentDescription = "Templates", tint = WaMuted, modifier = Modifier.size(20.dp))
                }
                IconButton(
                  onClick = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                  modifier = Modifier.size(36.dp),
                ) {
                  Icon(Icons.Default.PhotoLibrary, contentDescription = "Select multiple photos", tint = WaMuted, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { filePicker.launch("*/*") }, modifier = Modifier.size(36.dp)) {
                  Icon(Icons.Default.AttachFile, contentDescription = "Attach files", tint = WaMuted, modifier = Modifier.size(20.dp))
                }
              }
            }
          }

          Box(
            modifier = Modifier
              .size(46.dp)
              .clip(CircleShape)
              .background(if (text.isNotBlank()) WaAccentBright else Color(0xFF9EB5AE))
              .clickable(enabled = text.isNotBlank()) {
                val content = text
                text = ""
                if (noteMode) onSendNote(content) else onSendText(content)
              },
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
          }
        }
      }
    }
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
private fun MessageBubble(m: MessageDto, onOpenUrl: (String) -> Unit) {
  if (m.direction == "note") {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
      Surface(color = WaNoteBg, shape = RoundedCornerShape(8.dp), shadowElevation = 1.dp) {
        Text(
          text = "Note (${m.user?.name ?: "staff"}): ${m.body.orEmpty()}",
          color = WaNoteText,
          fontSize = 12.sp,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        )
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

  Box(
    modifier = Modifier.fillMaxWidth(),
    contentAlignment = if (isOut) Alignment.CenterEnd else Alignment.CenterStart,
  ) {
    Surface(
      color = if (isOut) WaOutBubble else Color.White,
      shape = shape,
      shadowElevation = 1.dp,
      modifier = Modifier.widthIn(min = 96.dp, max = 305.dp),
    ) {
      Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        if (isOut && m.user != null) {
          Text(m.user.name, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WaAccent)
        }
        if (m.type == "template") {
          Text("Template", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WaNoteText)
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
          m.type == "video" || m.type == "audio" || m.type == "document" -> {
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
            val url = m.location?.let { "https://maps.google.com/?q=${it.latitude},${it.longitude}" }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.clickable(enabled = url != null) { url?.let(onOpenUrl) },
            ) {
              Icon(Icons.Default.LocationOn, contentDescription = null, tint = WaAccent, modifier = Modifier.size(18.dp))
              Text(m.body ?: "Shared location", fontSize = 14.sp, color = WaAccent)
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
  }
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
