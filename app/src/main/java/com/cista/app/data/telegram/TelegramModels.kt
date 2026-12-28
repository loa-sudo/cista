package com.cista.app.data.telegram

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TelegramResponse<T>(
    val ok: Boolean,
    val result: T? = null,
    @SerialName("error_code") val errorCode: Int? = null,
    val description: String? = null,
    val parameters: TelegramResponseParameters? = null
)

@Serializable
data class TelegramResponseParameters(
    @SerialName("retry_after") val retryAfter: Int? = null,
    @SerialName("migrate_to_chat_id") val migrateToChatId: Long? = null
)

@Serializable
data class TgUser(
    val id: Long,
    @SerialName("is_bot") val isBot: Boolean = true,
    @SerialName("first_name") val firstName: String = "",
    val username: String? = null
)

@Serializable
data class TgChat(
    val id: Long,
    val type: String = "", // "channel", "supergroup", "group", "private"
    val title: String? = null,
    val username: String? = null,
    @SerialName("is_forum") val isForum: Boolean = false,
    @SerialName("pinned_message") val pinnedMessage: TgMessage? = null
)

@Serializable
data class TgPhotoSize(
    @SerialName("file_id") val fileId: String,
    @SerialName("file_unique_id") val fileUniqueId: String = "",
    val width: Int = 0,
    val height: Int = 0,
    @SerialName("file_size") val fileSize: Long? = null
)

@Serializable
data class TgDocument(
    @SerialName("file_id") val fileId: String,
    @SerialName("file_unique_id") val fileUniqueId: String = "",
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    @SerialName("file_size") val fileSize: Long? = null,
    val thumbnail: TgPhotoSize? = null
)

@Serializable
data class TgForumTopicCreated(
    val name: String = ""
)

@Serializable
data class TgMessage(
    @SerialName("message_id") val messageId: Long,
    @SerialName("message_thread_id") val messageThreadId: Int? = null,
    val chat: TgChat,
    val date: Long = 0L,
    val text: String? = null,
    val caption: String? = null,
    val document: TgDocument? = null,
    @SerialName("is_topic_message") val isTopicMessage: Boolean = false,
    @SerialName("forum_topic_created") val forumTopicCreated: TgForumTopicCreated? = null
)

@Serializable
data class TgChatMemberUpdated(
    val chat: TgChat,
    @SerialName("new_chat_member") val newChatMember: TgChatMember? = null
)

@Serializable
data class TgChatMember(
    val status: String = "", // "creator", "administrator", "member", "restricted", "left", "kicked"
    @SerialName("can_post_messages") val canPostMessages: Boolean? = null,
    @SerialName("can_delete_messages") val canDeleteMessages: Boolean? = null,
    @SerialName("can_pin_messages") val canPinMessages: Boolean? = null,
    @SerialName("can_manage_topics") val canManageTopics: Boolean? = null
)

@Serializable
data class TgUpdate(
    @SerialName("update_id") val updateId: Long,
    val message: TgMessage? = null,
    @SerialName("channel_post") val channelPost: TgMessage? = null,
    @SerialName("my_chat_member") val myChatMember: TgChatMemberUpdated? = null
)

@Serializable
data class TgFile(
    @SerialName("file_id") val fileId: String,
    @SerialName("file_unique_id") val fileUniqueId: String = "",
    @SerialName("file_size") val fileSize: Long? = null,
    @SerialName("file_path") val filePath: String? = null
)

data class DetectedChat(
    val chatId: Long,
    val title: String,
    val type: String,
    val isForum: Boolean,
    val detectedTopics: List<DetectedTopic> = emptyList(),
    val pinnedIndexDocument: TgDocument? = null,
    val pinnedIndexMessageId: Long? = null
)

data class DetectedTopic(
    val threadId: Int,
    val name: String
)

data class ConnectionCheckResult(
    val botUsername: String,
    val chatTitle: String,
    val chatType: String,
    val isForum: Boolean,
    val canPost: Boolean,
    val canPin: Boolean,
    val canDelete: Boolean,
    val existingPinnedIndexFileId: String?,
    val existingPinnedIndexMessageId: Long?
)
