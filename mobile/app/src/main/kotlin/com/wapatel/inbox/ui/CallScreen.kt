package com.wapatel.inbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wapatel.inbox.call.CallStatus
import com.wapatel.inbox.call.CallUiState
import com.wapatel.inbox.ui.theme.WaAccentBright
import com.wapatel.inbox.ui.theme.WaRail
import kotlinx.coroutines.delay

@Composable
fun CallScreen(
  call: CallUiState,
  onAccept: () -> Unit,
  onReject: () -> Unit,
  onEnd: () -> Unit,
  onToggleMute: () -> Unit,
  onToggleSpeaker: () -> Unit,
) {
  var seconds by remember(call.callId, call.connectedAtMs) { mutableIntStateOf(0) }

  LaunchedEffect(call.status, call.connectedAtMs) {
    val start = call.connectedAtMs
    if (call.status == CallStatus.CONNECTED && start != null) {
      while (true) {
        seconds = ((System.currentTimeMillis() - start) / 1000L).toInt().coerceAtLeast(0)
        delay(1000)
      }
    } else {
      seconds = 0
    }
  }

  val statusLabel = when (call.status) {
    CallStatus.RINGING_IN -> "Incoming WhatsApp voice call..."
    CallStatus.RINGING_OUT -> "Calling on WhatsApp..."
    CallStatus.CONNECTING -> "Connecting audio..."
    CallStatus.CONNECTED -> String.format("Connected · %02d:%02d", seconds / 60, seconds % 60)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(WaRail)
      .statusBarsPadding()
      .navigationBarsPadding()
      .padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 48.dp)) {
      Box(
        modifier = Modifier
          .size(104.dp)
          .background(WaAccentBright, CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = call.callerName.trim().take(2).uppercase().ifEmpty { "WA" },
          color = Color.White,
          fontSize = 34.sp,
          fontWeight = FontWeight.Bold,
        )
      }
      Spacer(Modifier.height(24.dp))
      Text(call.callerName, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
      if (call.callerPhone.isNotBlank() && call.callerPhone != call.callerName) {
        Spacer(Modifier.height(6.dp))
        Text(call.callerPhone, color = Color(0xFFB7D4CE), fontSize = 16.sp)
      }
      Spacer(Modifier.height(14.dp))
      Text(statusLabel, color = Color(0xFFD8F3EA), fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = 36.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (call.status == CallStatus.RINGING_IN) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FloatingActionButton(
            onClick = onReject,
            containerColor = Color(0xFFEA0038),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.size(68.dp),
          ) {
            Icon(Icons.Default.CallEnd, contentDescription = "Decline", modifier = Modifier.size(30.dp))
          }
          Spacer(Modifier.height(8.dp))
          Text("Decline", color = Color.White, fontSize = 13.sp)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FloatingActionButton(
            onClick = { if (!call.busy) onAccept() },
            containerColor = WaAccentBright,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.size(68.dp),
          ) {
            Icon(Icons.Default.Call, contentDescription = "Answer", modifier = Modifier.size(30.dp))
          }
          Spacer(Modifier.height(8.dp))
          Text("Answer", color = Color.White, fontSize = 13.sp)
        }
      } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FloatingActionButton(
            onClick = onToggleMute,
            containerColor = if (call.muted) Color(0xFFE9A800) else Color(0xFF2A3942),
            contentColor = if (call.muted) Color(0xFF111B21) else Color.White,
            shape = CircleShape,
            modifier = Modifier.size(58.dp),
          ) {
            Icon(if (call.muted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute")
          }
          Spacer(Modifier.height(8.dp))
          Text(if (call.muted) "Unmute" else "Mute", color = Color.White, fontSize = 12.sp)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FloatingActionButton(
            onClick = onEnd,
            containerColor = Color(0xFFEA0038),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.size(68.dp),
          ) {
            Icon(Icons.Default.CallEnd, contentDescription = "End call", modifier = Modifier.size(30.dp))
          }
          Spacer(Modifier.height(8.dp))
          Text("End", color = Color.White, fontSize = 13.sp)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FloatingActionButton(
            onClick = onToggleSpeaker,
            containerColor = if (call.speakerOn) WaAccentBright else Color(0xFF2A3942),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.size(58.dp),
          ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Speaker")
          }
          Spacer(Modifier.height(8.dp))
          Text(if (call.speakerOn) "Speaker On" else "Speaker", color = Color.White, fontSize = 12.sp)
        }
      }
    }
  }
}
