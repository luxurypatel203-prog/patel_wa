package com.wapatel.inbox.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.verticalScroll
import com.wapatel.inbox.data.ConversationDto
import com.wapatel.inbox.data.UserDto
import com.wapatel.inbox.ui.theme.WaAccent
import com.wapatel.inbox.ui.theme.WaAccentBright
import com.wapatel.inbox.ui.theme.WaBg
import com.wapatel.inbox.ui.theme.WaBorder
import com.wapatel.inbox.ui.theme.WaMuted
import com.wapatel.inbox.ui.theme.WaRail
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val FILTERS = listOf(
  "all" to "All",
  "unread" to "Unread",
  "mine" to "Mine",
  "unassigned" to "Unassigned",
  "expired" to "Expired",
)

@Composable
fun ChatListScreen(
  user: UserDto,
  conversations: List<ConversationDto>,
  totalConversations: Int,
  hasMoreConversations: Boolean,
  loadingMoreConversations: Boolean,
  unreadTotal: Int,
  filter: String,
  search: String,
  socketConnected: Boolean,
  onFilterChange: (String) -> Unit,
  onSearchChange: (String) -> Unit,
  onRefresh: () -> Unit,
  onLoadMore: () -> Unit,
  onOpenChat: (Long) -> Unit,
  onNewChat: (phone: String, name: String, onDone: () -> Unit) -> Unit,
  onLogout: () -> Unit,
  team: List<UserDto> = emptyList(),
  onRefreshTeam: () -> Unit = {},
  onAdminAddUser: (name: String, email: String, password: String, onDone: () -> Unit) -> Unit = { _, _, _, _ -> },
  onAdminUpdateUser: (userId: Long, name: String, email: String, password: String?, onDone: () -> Unit) -> Unit = { _, _, _, _, _ -> },
  onAdminToggleActive: (UserDto) -> Unit = {},
  onAdminLogoutDevices: (UserDto) -> Unit = {},
  onAdminDeleteUser: (UserDto) -> Unit = {},
) {
  var showNewDialog by remember { mutableStateOf(false) }
  var showAdminUsers by remember { mutableStateOf(false) }
  var searchOpen by remember { mutableStateOf(false) }

  Scaffold(
    contentWindowInsets = WindowInsets(0),
    floatingActionButton = {
      FloatingActionButton(
        onClick = { showNewDialog = true },
        containerColor = WaAccentBright,
        contentColor = Color.White,
        modifier = Modifier.navigationBarsPadding(),
      ) {
        Icon(Icons.Default.Add, contentDescription = "New chat")
      }
    },
  ) { _ ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.White),
    ) {
      // Dark WhatsApp header including status bar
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
            .padding(horizontal = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("WA Office Inbox", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
              Box(
                modifier = Modifier
                  .size(9.dp)
                  .background(if (socketConnected) WaAccentBright else Color(0xFFE9A800), CircleShape),
              )
            }
            Text(
              text = buildString {
                append(user.name)
                if (totalConversations > 0) append(" · $totalConversations chats")
                append(" · ")
                append(if (socketConnected) "Live connected" else "Connecting...")
              },
              fontSize = 12.sp,
              color = Color(0xFFB7D4CE),
            )
          }

          IconButton(onClick = {
            searchOpen = !searchOpen
            if (!searchOpen && search.isNotEmpty()) onSearchChange("")
          }) {
            Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, contentDescription = "Search", tint = Color.White)
          }
          IconButton(onClick = onRefresh) {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
          }
          if (user.role == "admin") {
            IconButton(onClick = {
              onRefreshTeam()
              showAdminUsers = true
            }) {
              Icon(Icons.Default.ManageAccounts, contentDescription = "Manage users", tint = Color.White)
            }
          }
          IconButton(onClick = onLogout) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Log out", tint = Color.White)
          }
        }
      }

      if (searchOpen) {
        OutlinedTextField(
          value = search,
          onValueChange = onSearchChange,
          placeholder = { Text("Search name, number or message") },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = WaMuted) },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        )
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FILTERS.forEach { (key, label) ->
          val chipText = if (key == "unread" && unreadTotal > 0) "$label ($unreadTotal)" else label
          FilterChip(
            selected = filter == key,
            onClick = { onFilterChange(key) },
            label = { Text(chipText, fontSize = 12.5.sp) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = Color(0xFFD8F3EA),
              selectedLabelColor = Color(0xFF0B5E4C),
            ),
          )
        }
      }

      HorizontalDivider(color = WaBorder)

      if (conversations.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
          Text("No chats found.", color = WaMuted, fontSize = 15.sp)
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(bottom = 84.dp),
        ) {
          items(conversations, key = { it.id }) { conv ->
            ConversationRow(conv = conv, onClick = { onOpenChat(conv.id) })
            HorizontalDivider(color = Color(0xFFF2F4F5))
          }
          if (hasMoreConversations) {
            item(key = "load_more_convs") {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
              ) {
                TextButton(
                  onClick = onLoadMore,
                  enabled = !loadingMoreConversations,
                ) {
                  Text(if (loadingMoreConversations) "Loading more chats..." else "Load more chats")
                }
              }
            }
          }
        }
      }
    }
  }

  if (showNewDialog) {
    NewChatDialog(
      onDismiss = { showNewDialog = false },
      onStart = { phone, name -> onNewChat(phone, name) { showNewDialog = false } },
    )
  }

  if (showAdminUsers && user.role == "admin") {
    AdminUsersDialog(
      team = team,
      onDismiss = { showAdminUsers = false },
      onRefresh = onRefreshTeam,
      onAddUser = onAdminAddUser,
      onUpdateUser = onAdminUpdateUser,
      onToggleActive = onAdminToggleActive,
      onLogoutDevices = onAdminLogoutDevices,
      onDeleteUser = onAdminDeleteUser,
    )
  }
}

@Composable
private fun ConversationRow(conv: ConversationDto, onClick: () -> Unit) {
  val (bg, fg) = remember(conv.contact.id) { avatarPalette(conv.contact.id) }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(52.dp)
        .background(bg, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Text(initialsOf(conv.contact.displayName), color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }

    Spacer(Modifier.width(14.dp))

    Column(modifier = Modifier.weight(1f)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = conv.contact.displayName,
          fontWeight = FontWeight.SemiBold,
          fontSize = 16.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = formatListTime(conv.lastMessageAt),
          fontSize = 12.sp,
          color = if (conv.unreadCount > 0) WaAccentBright else WaMuted,
        )
      }

      Spacer(Modifier.height(3.dp))

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
          text = conv.lastMessagePreview.orEmpty(),
          fontSize = 13.5.sp,
          color = WaMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (conv.unreadCount > 0) {
          Spacer(Modifier.width(8.dp))
          Box(
            modifier = Modifier
              .background(WaAccentBright, RoundedCornerShape(12.dp))
              .padding(horizontal = 7.dp, vertical = 2.dp),
          ) {
            Text(conv.unreadCount.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }
      }

      Spacer(Modifier.height(5.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        conv.contact.labels.firstOrNull()?.let { lbl ->
          TagBadge(lbl, Color(0xFFE3F2FD), Color(0xFF0D47A1))
        }
        if (!conv.windowOpen) {
          TagBadge("Window closed", WaBg, Color(0xFF3B4A54))
        }
        if (conv.status == "resolved") {
          TagBadge("Resolved", Color(0xFFDDF5E6), Color(0xFF11643A))
        }
        Text(conv.assignee?.name ?: "Unassigned", fontSize = 11.5.sp, color = WaMuted)
      }
    }
  }
}

@Composable
private fun TagBadge(text: String, bg: Color, fg: Color) {
  Text(
    text = text,
    color = fg,
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    modifier = Modifier
      .background(bg, RoundedCornerShape(6.dp))
      .padding(horizontal = 7.dp, vertical = 2.dp),
  )
}

@Composable
private fun NewChatDialog(onDismiss: () -> Unit, onStart: (phone: String, name: String) -> Unit) {
  var phone by remember { mutableStateOf("") }
  var name by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New WhatsApp Chat") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = phone,
          onValueChange = { phone = it },
          label = { Text("WhatsApp Number (+91...)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Customer Name (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("WhatsApp only allows a template as the first message to a new customer.", fontSize = 12.sp, color = WaMuted)
      }
    },
    confirmButton = {
      Button(
        onClick = { if (phone.isNotBlank()) onStart(phone, name) },
        enabled = phone.isNotBlank(),
        colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
      ) {
        Text("Continue")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

fun initialsOf(name: String?): String {
  val parts = name.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
  return when {
    parts.isEmpty() -> "?"
    parts.size == 1 -> parts[0].take(2).uppercase()
    else -> (parts.first().take(1) + parts.last().take(1)).uppercase()
  }
}

fun avatarPalette(id: Long): Pair<Color, Color> {
  val pairs = listOf(
    Color(0xFFD8F3EA) to Color(0xFF0B5E4C),
    Color(0xFFE3F2FD) to Color(0xFF1565C0),
    Color(0xFFFFF3E0) to Color(0xFFE65100),
    Color(0xFFF3E5F5) to Color(0xFF6A1B9A),
    Color(0xFFE8F5E9) to Color(0xFF2E7D32),
  )
  return pairs[abs(id.toInt()) % pairs.size]
}

private val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
private val dateFmt = DateTimeFormatter.ofPattern("dd MMM")

@Composable
private fun AdminUsersDialog(
  team: List<UserDto>,
  onDismiss: () -> Unit,
  onRefresh: () -> Unit,
  onAddUser: (name: String, email: String, password: String, onDone: () -> Unit) -> Unit,
  onUpdateUser: (userId: Long, name: String, email: String, password: String?, onDone: () -> Unit) -> Unit,
  onToggleActive: (UserDto) -> Unit,
  onLogoutDevices: (UserDto) -> Unit,
  onDeleteUser: (UserDto) -> Unit,
) {
  var addOpen by remember { mutableStateOf(false) }
  var newName by remember { mutableStateOf("") }
  var newEmail by remember { mutableStateOf("") }
  var newPassword by remember { mutableStateOf("") }
  var showNewPw by remember { mutableStateOf(false) }

  var editUserId by remember { mutableStateOf<Long?>(null) }
  var editName by remember { mutableStateOf("") }
  var editEmail by remember { mutableStateOf("") }
  var editPassword by remember { mutableStateOf("") }
  var showEditPw by remember { mutableStateOf(false) }
  var confirmDeleteUser by remember { mutableStateOf<UserDto?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.statusBars)
        .navigationBarsPadding(),
      color = WaBg,
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(WaRail)
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Users & Devices (Admin)",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.weight(1f).padding(start = 6.dp),
          )
          IconButton(onClick = onRefresh) {
            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
          }
        }

        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF2FBF8)),
            shape = RoundedCornerShape(12.dp),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text(
                text = "Admin is permanent. Regular users can stay logged in on 1 device at a time (new login automatically logs out previous device).",
                fontSize = 12.5.sp,
                color = Color(0xFF0B5E4C),
              )
              Button(
                onClick = { addOpen = !addOpen },
                colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(if (addOpen) "Cancel" else "+ Add New User", fontSize = 13.sp)
              }
            }
          }

          if (addOpen) {
            Card(
              colors = CardDefaults.cardColors(containerColor = Color.White),
              shape = RoundedCornerShape(12.dp),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Create User Login", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(
                  value = newName,
                  onValueChange = { newName = it },
                  label = { Text("Name") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = newEmail,
                  onValueChange = { newEmail = it },
                  label = { Text("Login Email / ID") },
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = newPassword,
                  onValueChange = { newPassword = it },
                  label = { Text("Password (8+ chars)") },
                  singleLine = true,
                  visualTransformation = if (showNewPw) VisualTransformation.None else PasswordVisualTransformation(),
                  trailingIcon = {
                    IconButton(onClick = { showNewPw = !showNewPw }) {
                      Icon(if (showNewPw) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                    }
                  },
                  modifier = Modifier.fillMaxWidth(),
                )
                Button(
                  onClick = {
                    onAddUser(newName, newEmail, newPassword) {
                      newName = ""
                      newEmail = ""
                      newPassword = ""
                      addOpen = false
                    }
                  },
                  enabled = newName.isNotBlank() && newEmail.isNotBlank() && newPassword.length >= 8,
                  colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text("Create User")
                }
              }
            }
          }

          team.forEach { u ->
            val isPermAdmin = u.isPrimaryAdmin || u.id == 1L || u.role == "admin"
            val isEditing = editUserId == u.id
            Card(
              colors = CardDefaults.cardColors(containerColor = Color.White),
              shape = RoundedCornerShape(12.dp),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                      Text(u.name, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                      TagBadge(
                        text = if (isPermAdmin) "Permanent Admin" else "User · 1 Device",
                        bg = if (isPermAdmin) Color(0xFFD8F3EA) else Color(0xFFEEF2F6),
                        fg = if (isPermAdmin) Color(0xFF075C49) else Color(0xFF3B4A54),
                      )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(u.email, fontSize = 13.sp, color = WaMuted)
                  }
                  TagBadge(
                    text = when {
                      !u.isActive -> "Disabled"
                      u.onlineDevices > 0 -> "Online (${u.onlineDevices})"
                      else -> "Active"
                    },
                    bg = when {
                      !u.isActive -> Color(0xFFFFE4E6)
                      u.onlineDevices > 0 -> Color(0xFFDCFCE7)
                      else -> Color(0xFFF1F5F9)
                    },
                    fg = when {
                      !u.isActive -> Color(0xFFA11D33)
                      u.onlineDevices > 0 -> Color(0xFF166534)
                      else -> Color(0xFF475569)
                    },
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedButton(
                    onClick = {
                      if (isEditing) {
                        editUserId = null
                      } else {
                        editUserId = u.id
                        editName = u.name
                        editEmail = u.email
                        editPassword = ""
                        showEditPw = false
                      }
                    },
                  ) {
                    Text(if (isEditing) "Close" else "Change ID / Password", fontSize = 12.sp)
                  }
                  OutlinedButton(onClick = { onLogoutDevices(u) }) {
                    Text("Logout Devices", fontSize = 12.sp)
                  }
                  if (!isPermAdmin) {
                    OutlinedButton(onClick = { onToggleActive(u) }) {
                      Text(if (u.isActive) "Disable" else "Enable", fontSize = 12.sp, color = if (u.isActive) Color(0xFFC0392B) else WaAccent)
                    }
                    IconButton(onClick = { confirmDeleteUser = u }) {
                      Icon(Icons.Default.Delete, contentDescription = "Delete user", tint = Color(0xFFC0392B))
                    }
                  }
                }

                if (isEditing) {
                  HorizontalDivider(color = WaBorder)
                  OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  OutlinedTextField(
                    value = editEmail,
                    onValueChange = { editEmail = it },
                    label = { Text("Login Email / ID") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  OutlinedTextField(
                    value = editPassword,
                    onValueChange = { editPassword = it },
                    label = { Text("New Password (blank = keep same)") },
                    singleLine = true,
                    visualTransformation = if (showEditPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                      IconButton(onClick = { showEditPw = !showEditPw }) {
                        Icon(if (showEditPw) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                      }
                    },
                    modifier = Modifier.fillMaxWidth(),
                  )
                  Button(
                    onClick = {
                      onUpdateUser(u.id, editName, editEmail, editPassword.takeIf { it.isNotBlank() }) {
                        editUserId = null
                        editPassword = ""
                      }
                    },
                    enabled = editName.isNotBlank() && editEmail.isNotBlank() && (editPassword.isEmpty() || editPassword.length >= 8),
                    colors = ButtonDefaults.buttonColors(containerColor = WaAccent),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Text("Save Changes")
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  confirmDeleteUser?.let { target ->
    AlertDialog(
      onDismissRequest = { confirmDeleteUser = null },
      title = { Text("Delete User?") },
      text = { Text("Delete ${target.name} (${target.email}) and log out their devices?") },
      confirmButton = {
        Button(
          onClick = {
            onDeleteUser(target)
            confirmDeleteUser = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD93025)),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { confirmDeleteUser = null }) { Text("Cancel") }
      },
    )
  }
}

fun formatListTime(iso: String?): String {
  if (iso.isNullOrBlank()) return ""
  return runCatching {
    val inst = Instant.parse(iso)
    val zdt = inst.atZone(ZoneId.systemDefault())
    val today = Instant.now().atZone(ZoneId.systemDefault()).toLocalDate()
    if (zdt.toLocalDate() == today) zdt.format(timeFmt) else zdt.format(dateFmt)
  }.getOrDefault("")
}
