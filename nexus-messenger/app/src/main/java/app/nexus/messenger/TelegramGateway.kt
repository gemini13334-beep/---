package app.nexus.messenger

import kotlinx.coroutines.flow.StateFlow

sealed interface TelegramAuthState {
    data object Unavailable : TelegramAuthState
    data object PhoneRequired : TelegramAuthState
    data object CodeRequired : TelegramAuthState
    data object PasswordRequired : TelegramAuthState
    data object Ready : TelegramAuthState
    data object Closed : TelegramAuthState
    data class Failure(val description: String) : TelegramAuthState
}

data class TelegramChat(val id: Long, val title: String, val unreadCount: Int)
data class TelegramMessage(val id: Long, val chatId: Long, val text: String, val outgoing: Boolean)

interface TelegramGateway {
    val authorization: StateFlow<TelegramAuthState>
    val chats: StateFlow<List<TelegramChat>>
    suspend fun submitPhone(phone: String)
    suspend fun submitCode(code: String)
    suspend fun submitPassword(password: String)
    suspend fun loadMessages(chatId: Long): List<TelegramMessage>
    suspend fun sendText(chatId: Long, text: String)
    suspend fun close()
}
