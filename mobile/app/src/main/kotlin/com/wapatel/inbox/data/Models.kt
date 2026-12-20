package com.wapatel.inbox.data

import com.google.gson.annotations.SerializedName

data class UserDto(
  val id: Long,
  val name: String,
  val email: String,
  val role: String = "agent",
  @SerializedName("is_active") val isActive: Boolean = true,
  @SerializedName("is_primary_admin") val isPrimaryAdmin: Boolean = false,
  @SerializedName("online_devices") val onlineDevices: Int = 0,
  @SerializedName("push_devices") val pushDevices: Int = 0,
)

data class SingleUserResponse(
  val data: UserDto,
)

data class LoginResponse(
  val token: String,
  val user: UserDto,
)

data class MeResponse(
  val user: UserDto,
)

data class NoteDto(
  val id: Long,
  val body: String,
  val user: String? = null,
  @SerializedName("created_at") val createdAt: String? = null,
)

data class ContactDto(
  val id: Long,
  @SerializedName("wa_id") val waId: String,
  val phone: String,
  val name: String? = null,
  @SerializedName("profile_name") val profileName: String? = null,
  @SerializedName("display_name") val displayName: String,
  val labels: List<String> = emptyList(),
  val source: String? = null,
  val blocked: Boolean = false,
  @SerializedName("created_at") val createdAt: String? = null,
  val notes: List<NoteDto>? = null,
)

data class AssigneeDto(
  val id: Long,
  val name: String,
)

data class ConversationDto(
  val id: Long,
  val status: String = "open",
  @SerializedName("unread_count") val unreadCount: Int = 0,
  @SerializedName("last_message_preview") val lastMessagePreview: String? = null,
  @SerializedName("last_message_at") val lastMessageAt: String? = null,
  @SerializedName("window_expires_at") val windowExpiresAt: String? = null,
  @SerializedName("window_open") val windowOpen: Boolean = false,
  val assignee: AssigneeDto? = null,
  val contact: ContactDto,
)

data class CountsDto(
  val unread: Int = 0,
  val total: Int = 0,
)

data class PaginationMeta(
  val page: Int = 1,
  val limit: Int = 500,
  val total: Int = 0,
  @SerializedName("has_more") val hasMore: Boolean = false,
)

data class ConversationsResponse(
  val data: List<ConversationDto> = emptyList(),
  val counts: CountsDto? = null,
  val meta: PaginationMeta? = null,
)

data class SingleConversationResponse(
  val data: ConversationDto,
)

data class SingleContactResponse(
  val data: ContactDto,
)

data class LocationDto(
  val latitude: Double,
  val longitude: Double,
  val name: String? = null,
  val address: String? = null,
)

data class QuotedMessageDto(
  val id: Long,
  @SerializedName("wa_message_id") val waMessageId: String? = null,
  val direction: String = "in",
  val type: String = "text",
  val body: String? = null,
  @SerializedName("file_name") val fileName: String? = null,
  @SerializedName("media_url") val mediaUrl: String? = null,
  val sender: String? = null,
)

data class ResolvedLocationDto(
  val latitude: Double,
  val longitude: Double,
  val name: String? = null,
)

data class ResolveLocationResponse(
  val data: ResolvedLocationDto,
)

data class PlaceSuggestionDto(
  val name: String,
  val address: String = "",
  val latitude: Double,
  val longitude: Double,
)

data class LocationSearchResponse(
  val data: List<PlaceSuggestionDto> = emptyList(),
)

data class ReverseLocationResponse(
  val data: PlaceSuggestionDto,
)

data class MessageDto(
  val id: Long,
  @SerializedName("conversation_id") val conversationId: Long,
  val direction: String, // in | out | note
  val type: String = "text",
  val body: String? = null,
  val status: String = "pending",
  val error: String? = null,
  @SerializedName("wa_message_id") val waMessageId: String? = null,
  @SerializedName("reply_to_wa_id") val replyToWaId: String? = null,
  @SerializedName("reply_to") val replyTo: QuotedMessageDto? = null,
  @SerializedName("media_url") val mediaUrl: String? = null,
  @SerializedName("media_pending") val mediaPending: Boolean = false,
  @SerializedName("media_mime") val mediaMime: String? = null,
  val voice: Boolean = false,
  @SerializedName("file_name") val fileName: String? = null,
  @SerializedName("file_size") val fileSize: Long? = null,
  val location: LocationDto? = null,
  val user: AssigneeDto? = null,
  @SerializedName("created_at") val createdAt: String? = null,
)

data class MessagesResponse(
  val data: List<MessageDto> = emptyList(),
  val meta: PaginationMeta? = null,
)

data class SingleMessageResponse(
  val data: MessageDto,
)

data class DeleteMessageResponse(
  val ok: Boolean = true,
  val id: Long = 0,
  val conversation: ConversationDto? = null,
)

data class TemplateDto(
  val id: Long,
  val name: String,
  val language: String,
  val category: String? = null,
  val status: String? = null,
  val body: String = "",
  @SerializedName("param_count") val paramCount: Int = 0,
)

data class TemplatesResponse(
  val data: List<TemplateDto> = emptyList(),
)

data class QuickReplyDto(
  val id: Long,
  val title: String,
  val body: String,
)

data class QuickRepliesResponse(
  val data: List<QuickReplyDto> = emptyList(),
)

data class TeamResponse(
  val data: List<UserDto> = emptyList(),
)

data class ActiveCallDto(
  val callId: String,
  val conversationId: Long,
  val direction: String,
  val status: String,
  val contact: ContactDto? = null,
  val sdpOffer: String? = null,
  val startedAt: String? = null,
  val connectedAt: String? = null,
)

data class ActiveCallsResponse(
  val data: List<ActiveCallDto> = emptyList(),
)

data class StartCallData(
  val callId: String,
  val conversationId: Long,
  val contact: ContactDto? = null,
  val startedAt: String? = null,
)

data class StartCallResponse(
  val data: StartCallData,
)

data class ErrorBody(
  val message: String? = null,
)
