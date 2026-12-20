package com.wapatel.inbox.data

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(override val message: String, val status: Int = 0) : Exception(message)

object ApiClient {
  private val gson = Gson()
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(45, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .build()

  private fun apiUrl(path: String): String = "${Prefs.serverUrl}/api$path"

  private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

  private suspend fun <T> execute(request: Request, clazz: Class<T>): T = withContext(Dispatchers.IO) {
    client.newCall(request).execute().use { res ->
      val bodyStr = res.body?.string().orEmpty()
      if (res.code == 401) {
        RealtimeClient.notifyAuthRevoked()
      }
      if (!res.isSuccessful) {
        val errMsg = runCatching { gson.fromJson(bodyStr, ErrorBody::class.java)?.message }.getOrNull()
        throw ApiException(errMsg?.takeIf { it.isNotBlank() } ?: "Request failed (${res.code})", res.code)
      }
      if (clazz == Unit::class.java) {
        @Suppress("UNCHECKED_CAST")
        return@use Unit as T
      }
      gson.fromJson(bodyStr, clazz)
    }
  }

  private fun authRequest(path: String): Request.Builder {
    val b = Request.Builder()
      .url(apiUrl(path))
      .header("Accept", "application/json")
    Prefs.token?.let { b.header("Authorization", "Bearer $it") }
    return b
  }

  private fun jsonBody(map: Any): okhttp3.RequestBody = gson.toJson(map).toRequestBody(jsonMedia)

  suspend fun login(email: String, password: String): LoginResponse {
    val req = Request.Builder()
      .url(apiUrl("/login"))
      .header("Accept", "application/json")
      .post(jsonBody(mapOf("email" to email.trim(), "password" to password)))
      .build()
    return execute(req, LoginResponse::class.java)
  }

  suspend fun me(): UserDto = execute(authRequest("/me").get().build(), MeResponse::class.java).user

  suspend fun logout() {
    runCatching { execute(authRequest("/logout").post("{}".toRequestBody(jsonMedia)).build(), Unit::class.java) }
  }

  suspend fun registerDevice(fcmToken: String) {
    if (Prefs.token.isNullOrBlank() || fcmToken.isBlank()) return
    execute(
      authRequest("/devices").post(jsonBody(mapOf("token" to fcmToken, "platform" to "android"))).build(),
      Unit::class.java,
    )
  }

  suspend fun unregisterDevice(fcmToken: String) {
    if (Prefs.token.isNullOrBlank() || fcmToken.isBlank()) return
    runCatching {
      execute(authRequest("/devices").delete(jsonBody(mapOf("token" to fcmToken))).build(), Unit::class.java)
    }
  }

  suspend fun getConversations(filter: String, search: String, page: Int = 1): ConversationsResponse {
    val url = apiUrl("/conversations").toHttpUrlOrNull()!!.newBuilder()
      .addQueryParameter("filter", filter)
      .addQueryParameter("search", search)
      .addQueryParameter("page", page.toString())
      .build()
    val req = Request.Builder().url(url).header("Accept", "application/json")
      .apply { Prefs.token?.let { header("Authorization", "Bearer $it") } }
      .get().build()
    return execute(req, ConversationsResponse::class.java)
  }

  suspend fun createConversation(phone: String, name: String): ConversationDto =
    execute(
      authRequest("/conversations").post(jsonBody(mapOf("phone" to phone.trim(), "name" to name.trim()))).build(),
      SingleConversationResponse::class.java,
    ).data

  suspend fun getConversation(id: Long): ConversationDto =
    execute(authRequest("/conversations/$id").get().build(), SingleConversationResponse::class.java).data

  suspend fun updateConversation(id: Long, patch: Map<String, Any?>): ConversationDto =
    execute(authRequest("/conversations/$id").patch(jsonBody(patch)).build(), SingleConversationResponse::class.java).data

  suspend fun markRead(id: Long) {
    execute(authRequest("/conversations/$id/read").post("{}".toRequestBody(jsonMedia)).build(), Unit::class.java)
  }

  suspend fun getMessagesResponse(convId: Long, beforeId: Long? = null): MessagesResponse {
    val path = if (beforeId != null) "/conversations/$convId/messages?before=$beforeId" else "/conversations/$convId/messages"
    return execute(authRequest(path).get().build(), MessagesResponse::class.java)
  }

  suspend fun getMessages(convId: Long, beforeId: Long? = null): List<MessageDto> =
    getMessagesResponse(convId, beforeId).data

  suspend fun sendText(convId: Long, text: String, replyToWaId: String? = null): MessageDto {
    val body = mutableMapOf<String, Any>("text" to text)
    if (!replyToWaId.isNullOrBlank()) body["reply_to"] = replyToWaId
    return execute(authRequest("/conversations/$convId/messages").post(jsonBody(body)).build(), SingleMessageResponse::class.java).data
  }

  suspend fun deleteMessage(convId: Long, messageId: Long): DeleteMessageResponse =
    execute(authRequest("/conversations/$convId/messages/$messageId").delete().build(), DeleteMessageResponse::class.java)

  suspend fun sendNote(convId: Long, note: String): MessageDto =
    execute(authRequest("/conversations/$convId/messages").post(jsonBody(mapOf("note" to note))).build(), SingleMessageResponse::class.java).data

  suspend fun sendTemplate(convId: Long, templateId: Long, params: List<String>): MessageDto =
    execute(
      authRequest("/conversations/$convId/messages").post(jsonBody(mapOf("template_id" to templateId, "params" to params))).build(),
      SingleMessageResponse::class.java,
    ).data

  suspend fun sendFile(
    convId: Long,
    bytes: ByteArray,
    fileName: String,
    mimeType: String,
    caption: String?,
    replyToWaId: String? = null,
    voice: Boolean = false,
  ): MessageDto {
    val fileBody = bytes.toRequestBody(mimeType.toMediaType())
    val mp = MultipartBody.Builder().setType(MultipartBody.FORM)
      .addFormDataPart("file", fileName, fileBody)
      .apply {
        if (!caption.isNullOrBlank()) addFormDataPart("caption", caption.trim())
        if (!replyToWaId.isNullOrBlank()) addFormDataPart("reply_to", replyToWaId)
        if (voice) addFormDataPart("voice", "1")
      }
      .build()
    return execute(authRequest("/conversations/$convId/messages").post(mp).build(), SingleMessageResponse::class.java).data
  }

  suspend fun sendLocation(
    convId: Long,
    latitude: Double,
    longitude: Double,
    name: String?,
    address: String?,
    replyToWaId: String? = null,
  ): MessageDto {
    val loc = mutableMapOf<String, Any>("latitude" to latitude, "longitude" to longitude)
    if (!name.isNullOrBlank()) loc["name"] = name.trim()
    if (!address.isNullOrBlank()) loc["address"] = address.trim()
    val body = mutableMapOf<String, Any>("location" to loc)
    if (!replyToWaId.isNullOrBlank()) body["reply_to"] = replyToWaId
    return execute(authRequest("/conversations/$convId/messages").post(jsonBody(body)).build(), SingleMessageResponse::class.java).data
  }

  suspend fun resolveLocation(input: String): ResolvedLocationDto =
    execute(
      authRequest("/resolve-location").post(jsonBody(mapOf("input" to input))).build(),
      ResolveLocationResponse::class.java,
    ).data

  suspend fun searchLocation(query: String, lat: Double? = null, lng: Double? = null): List<PlaceSuggestionDto> {
    val b = apiUrl("/location/search").toHttpUrlOrNull()!!.newBuilder()
      .addQueryParameter("q", query)
    if (lat != null && lng != null) {
      b.addQueryParameter("lat", lat.toString())
      b.addQueryParameter("lng", lng.toString())
    }
    val req = Request.Builder().url(b.build()).header("Accept", "application/json")
      .apply { Prefs.token?.let { header("Authorization", "Bearer $it") } }
      .get().build()
    return execute(req, LocationSearchResponse::class.java).data
  }

  suspend fun reverseLocation(lat: Double, lng: Double): PlaceSuggestionDto =
    execute(
      authRequest("/location/reverse?lat=$lat&lng=$lng").get().build(),
      ReverseLocationResponse::class.java,
    ).data

  suspend fun updateContact(contactId: Long, patch: Map<String, Any?>): ContactDto =
    execute(authRequest("/contacts/$contactId").patch(jsonBody(patch)).build(), SingleContactResponse::class.java).data

  suspend fun addContactNote(contactId: Long, body: String): ContactDto =
    execute(authRequest("/contacts/$contactId/notes").post(jsonBody(mapOf("body" to body))).build(), SingleContactResponse::class.java).data

  suspend fun getTemplates(): List<TemplateDto> =
    execute(authRequest("/templates").get().build(), TemplatesResponse::class.java).data

  suspend fun syncTemplates(): List<TemplateDto> =
    execute(authRequest("/templates/sync").post("{}".toRequestBody(jsonMedia)).build(), TemplatesResponse::class.java).data

  suspend fun getQuickReplies(): List<QuickReplyDto> =
    execute(authRequest("/quick-replies").get().build(), QuickRepliesResponse::class.java).data

  suspend fun getTeam(): List<UserDto> =
    execute(authRequest("/team").get().build(), TeamResponse::class.java).data

  suspend fun createUser(name: String, email: String, password: String): UserDto =
    execute(
      authRequest("/team").post(jsonBody(mapOf("name" to name.trim(), "email" to email.trim(), "password" to password))).build(),
      SingleUserResponse::class.java,
    ).data

  suspend fun updateUser(userId: Long, patch: Map<String, Any?>): UserDto =
    execute(
      authRequest("/team/$userId").patch(jsonBody(patch)).build(),
      SingleUserResponse::class.java,
    ).data

  suspend fun logoutUserDevices(userId: Long) {
    execute(authRequest("/team/$userId/logout-devices").post("{}".toRequestBody(jsonMedia)).build(), Unit::class.java)
  }

  suspend fun deleteUser(userId: Long) {
    execute(authRequest("/team/$userId").delete().build(), Unit::class.java)
  }

  suspend fun getActiveCalls(): List<ActiveCallDto> =
    execute(authRequest("/calls/active").get().build(), ActiveCallsResponse::class.java).data

  suspend fun requestCallPermission(convId: Long): MessageDto =
    execute(authRequest("/conversations/$convId/call-permission").post("{}".toRequestBody(jsonMedia)).build(), SingleMessageResponse::class.java).data

  suspend fun startCall(convId: Long, sdpOffer: String): StartCallData =
    execute(authRequest("/conversations/$convId/call").post(jsonBody(mapOf("sdp" to sdpOffer))).build(), StartCallResponse::class.java).data

  suspend fun acceptCall(callId: String, sdpAnswer: String) {
    execute(authRequest("/calls/${enc(callId)}/accept").post(jsonBody(mapOf("sdp" to sdpAnswer))).build(), Unit::class.java)
  }

  suspend fun rejectCall(callId: String) {
    execute(authRequest("/calls/${enc(callId)}/reject").post("{}".toRequestBody(jsonMedia)).build(), Unit::class.java)
  }

  suspend fun terminateCall(callId: String) {
    execute(authRequest("/calls/${enc(callId)}/terminate").post("{}".toRequestBody(jsonMedia)).build(), Unit::class.java)
  }
}
