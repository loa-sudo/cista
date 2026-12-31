package com.cista.app.data.telegram

import com.cista.app.core.TelegramApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class TelegramBotApiClient(
    private val baseUrl: String = "https://api.telegram.org",
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private fun apiUrl(token: String, method: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/bot${token.trim()}/$method"
    }

    private fun fileUrl(token: String, filePath: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/file/bot${token.trim()}/${filePath.trimStart('/')}"
    }

    suspend fun getMe(token: String): TgUser = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(apiUrl(token, "getMe"))
            .get()
            .build()
        executeAndDecode(request, TgUser.serializer())
    }

    suspend fun getChat(token: String, chatId: String): TgChat = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("chat_id", chatId.trim())
            .build()
        val request = Request.Builder()
            .url(apiUrl(token, "getChat"))
            .post(body)
            .build()
        executeAndDecode(request, TgChat.serializer())
    }

    suspend fun getChatMember(token: String, chatId: String, userId: Long): TgChatMember =
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("chat_id", chatId.trim())
                .add("user_id", userId.toString())
                .build()
            val request = Request.Builder()
                .url(apiUrl(token, "getChatMember"))
                .post(body)
                .build()
            executeAndDecode(request, TgChatMember.serializer())
        }

    suspend fun getUpdates(
        token: String,
        offset: Long? = null,
        timeoutSeconds: Int = 0
    ): List<TgUpdate> = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("limit", "50")
            .add("timeout", timeoutSeconds.toString())
        if (offset != null) {
            form.add("offset", offset.toString())
        }
        val request = Request.Builder()
            .url(apiUrl(token, "getUpdates"))
            .post(form.build())
            .build()
        executeAndDecode(request, ListSerializer(TgUpdate.serializer()))
    }

    /**
     * Scans recent bot updates to auto-detect private channels, groups, and any forum topics
     * without requiring the user to manually look up -100... chat IDs.
     */
    suspend fun detectCandidateChats(token: String): List<DetectedChat> {
        val updates = getUpdates(token, timeoutSeconds = 0)
        val chatsById = linkedMapOf<Long, TgChat>()
        val topicsByChat = mutableMapOf<Long, LinkedHashMap<Int, String>>()

        for (update in updates) {
            val msg = update.channelPost ?: update.message
            if (msg != null && msg.chat.type != "private") {
                chatsById[msg.chat.id] = msg.chat
                val threadId = msg.messageThreadId
                if (threadId != null && threadId > 0) {
                    val map = topicsByChat.getOrPut(msg.chat.id) { linkedMapOf() }
                    val topicName = msg.forumTopicCreated?.name
                        ?: map[threadId]
                        ?: "Tema #$threadId"
                    map[threadId] = topicName
                }
            }
            val memberUpdate = update.myChatMember
            if (memberUpdate != null && memberUpdate.chat.type != "private") {
                chatsById[memberUpdate.chat.id] = memberUpdate.chat
            }
        }

        return chatsById.values.map { rawChat ->
            val detailed = runCatching { getChat(token, rawChat.id.toString()) }.getOrDefault(rawChat)
            val topics = topicsByChat[detailed.id]?.map { (id, name) ->
                DetectedTopic(threadId = id, name = name)
            }.orEmpty()
            val pinnedDoc = detailed.pinnedMessage?.document
                ?.takeIf { it.fileName?.startsWith("cista-index") == true }
            DetectedChat(
                chatId = detailed.id,
                title = detailed.title ?: detailed.username ?: "Chat ${detailed.id}",
                type = detailed.type,
                isForum = detailed.isForum,
                detectedTopics = topics,
                pinnedIndexDocument = pinnedDoc,
                pinnedIndexMessageId = if (pinnedDoc != null) detailed.pinnedMessage?.messageId else null
            )
        }
    }

    suspend fun verifyConnection(
        token: String,
        chatId: String,
        topicId: Int? = null
    ): ConnectionCheckResult {
        val me = getMe(token)
        val chat = getChat(token, chatId)
        val member = runCatching { getChatMember(token, chatId, me.id) }.getOrNull()

        val isAdminOrCreator = member?.status == "administrator" || member?.status == "creator"
        val canPost = when (chat.type) {
            "channel" -> isAdminOrCreator && (member?.canPostMessages != false)
            else -> member?.status != "kicked" && member?.status != "left"
        }
        val canPin = isAdminOrCreator && (member?.canPinMessages != false)
        val canDelete = isAdminOrCreator && (member?.canDeleteMessages != false)

        // Send and immediately remove a silent verification message so the user knows delivery works
        val testMsg = sendMessage(
            token = token,
            chatId = chatId,
            text = "Cista. — Conexión verificada correctamente.",
            topicId = topicId,
            disableNotification = true
        )
        runCatching { deleteMessage(token, chatId, testMsg.messageId) }

        val pinnedDoc = chat.pinnedMessage?.document
            ?.takeIf { it.fileName?.startsWith("cista-index") == true }

        return ConnectionCheckResult(
            botUsername = me.username ?: me.firstName,
            chatTitle = chat.title ?: chat.username ?: chatId,
            chatType = chat.type,
            isForum = chat.isForum,
            canPost = canPost,
            canPin = canPin,
            canDelete = canDelete,
            existingPinnedIndexFileId = pinnedDoc?.fileId,
            existingPinnedIndexMessageId = if (pinnedDoc != null) chat.pinnedMessage?.messageId else null
        )
    }

    suspend fun sendMessage(
        token: String,
        chatId: String,
        text: String,
        topicId: Int? = null,
        parseMode: String = "HTML",
        disableNotification: Boolean = true
    ): TgMessage = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("chat_id", chatId.trim())
            .add("text", text)
            .add("parse_mode", parseMode)
            .add("disable_notification", disableNotification.toString())
        if (topicId != null && topicId > 0) {
            form.add("message_thread_id", topicId.toString())
        }
        val request = Request.Builder()
            .url(apiUrl(token, "sendMessage"))
            .post(form.build())
            .build()
        executeAndDecode(request, TgMessage.serializer())
    }

    suspend fun sendDocument(
        token: String,
        chatId: String,
        file: File,
        uploadFileName: String,
        mimeType: String,
        captionHtml: String? = null,
        thumbnailFile: File? = null,
        topicId: Int? = null,
        disableNotification: Boolean = true,
        onProgress: ((Float) -> Unit)? = null
    ): TgMessage = withContext(Dispatchers.IO) {
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId.trim())
            .addFormDataPart("disable_content_type_detection", "true")
            .addFormDataPart("disable_notification", disableNotification.toString())

        if (topicId != null && topicId > 0) {
            multipart.addFormDataPart("message_thread_id", topicId.toString())
        }

        if (!captionHtml.isNullOrBlank()) {
            multipart.addFormDataPart("caption", captionHtml)
            multipart.addFormDataPart("parse_mode", "HTML")
        }

        val mediaType = runCatching { mimeType.toMediaType() }
            .getOrDefault("application/octet-stream".toMediaType())

        val docBody = ProgressFileRequestBody(file, mediaType, onProgress)
        multipart.addFormDataPart("document", uploadFileName, docBody)

        if (thumbnailFile != null && thumbnailFile.exists() && thumbnailFile.length() in 1..200_000) {
            val thumbBody = ProgressFileRequestBody(thumbnailFile, "image/jpeg".toMediaType(), null)
            multipart.addFormDataPart("thumbnail", "attach://thumb")
            multipart.addFormDataPart("thumb", "thumb.jpg", thumbBody)
        }

        val request = Request.Builder()
            .url(apiUrl(token, "sendDocument"))
            .post(multipart.build())
            .build()
        executeAndDecode(request, TgMessage.serializer())
    }

    suspend fun pinChatMessage(
        token: String,
        chatId: String,
        messageId: Long,
        disableNotification: Boolean = true
    ): Boolean = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("chat_id", chatId.trim())
            .add("message_id", messageId.toString())
            .add("disable_notification", disableNotification.toString())
            .build()
        val request = Request.Builder()
            .url(apiUrl(token, "pinChatMessage"))
            .post(body)
            .build()
        executeAndDecode(request, Boolean.serializer())
    }

    suspend fun deleteMessage(
        token: String,
        chatId: String,
        messageId: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("chat_id", chatId.trim())
            .add("message_id", messageId.toString())
            .build()
        val request = Request.Builder()
            .url(apiUrl(token, "deleteMessage"))
            .post(body)
            .build()
        executeAndDecode(request, Boolean.serializer())
    }

    suspend fun getFile(token: String, fileId: String): TgFile = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("file_id", fileId)
            .build()
        val request = Request.Builder()
            .url(apiUrl(token, "getFile"))
            .post(body)
            .build()
        executeAndDecode(request, TgFile.serializer())
    }

    suspend fun downloadFile(
        token: String,
        fileId: String,
        destination: File,
        onProgress: ((Float) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        val tgFile = getFile(token, fileId)
        val remotePath = tgFile.filePath
            ?: throw TelegramApiException(400, "Telegram no devolvió ruta de descarga para el archivo.")
        val request = Request.Builder()
            .url(fileUrl(token, remotePath))
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw TelegramApiException(response.code, "No se pudo descargar el archivo (${response.code})")
            }
            val body = response.body ?: throw IOException("Respuesta vacía al descargar archivo.")
            val total = body.contentLength().takeIf { it > 0 } ?: tgFile.fileSize ?: -1L
            destination.parentFile?.mkdirs()
            val tempFile = File(destination.parentFile, "${destination.name}.tmp")
            var lastEmitMs = 0L
            var lastProgress = -1f
            try {
                tempFile.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    val input = body.byteStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        copied += read
                        if (total > 0 && onProgress != null) {
                            val fraction = (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastEmitMs >= PROGRESS_THROTTLE_MS || fraction - lastProgress >= PROGRESS_MIN_DELTA) {
                                lastEmitMs = nowMs
                                lastProgress = fraction
                                onProgress(fraction)
                            }
                        }
                    }
                    out.flush()
                }
                if (destination.exists()) {
                    destination.delete()
                }
                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }
                onProgress?.invoke(1f)
                destination
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }
    }

    private fun <T> executeAndDecode(request: Request, serializer: KSerializer<T>): T {
        okHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (raw.isBlank()) {
                throw TelegramApiException(response.code, "Respuesta vacía del servidor de Telegram")
            }
            val wrapper = json.decodeFromString(TelegramResponse.serializer(serializer), raw)
            if (!wrapper.ok || wrapper.result == null) {
                throw TelegramApiException(
                    errorCode = wrapper.errorCode ?: response.code,
                    description = wrapper.description ?: "Error desconocido de Telegram",
                    retryAfterSeconds = wrapper.parameters?.retryAfter
                )
            }
            return wrapper.result
        }
    }

    companion object {
        private const val PROGRESS_THROTTLE_MS = 80L
        private const val PROGRESS_MIN_DELTA = 0.02f

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(180, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}

private class ProgressFileRequestBody(
    private val file: File,
    private val contentType: MediaType,
    private val onProgress: ((Float) -> Unit)?
) : RequestBody() {

    override fun contentType(): MediaType = contentType
    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = contentLength().coerceAtLeast(1L)
        var lastEmitMs = 0L
        var lastProgress = -1f
        file.source().use { source ->
            var uploaded = 0L
            val bufferSize = 32L * 1024L
            while (true) {
                val read = source.read(sink.buffer, bufferSize)
                if (read == -1L) break
                uploaded += read
                sink.flush()
                if (onProgress != null) {
                    val fraction = (uploaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    val nowMs = System.currentTimeMillis()
                    if (fraction >= 1f || nowMs - lastEmitMs >= 80L || fraction - lastProgress >= 0.02f) {
                        lastEmitMs = nowMs
                        lastProgress = fraction
                        onProgress.invoke(fraction)
                    }
                }
            }
        }
    }
}
