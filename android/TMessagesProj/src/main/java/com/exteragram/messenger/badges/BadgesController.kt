package com.exteragram.messenger.badges

import com.exteragram.messenger.utils.network.RemoteUtils
import org.telegram.messenger.ChatObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import java.util.Locale

data class BadgeDTO(val documentId: Long = 0L)

object BadgesController {
    @JvmField
    val TRUSTED_BADGE: BadgeDTO = BadgeDTO(0L)

    // Explicit allowlist of official plugin channels verified via Telegram server-signed org.telegram.tlgen.TLGen_Chat usernames.
    // Third-party community repositories (e.g. SWAGA, user-added channels, local files) stay marked as unknown source.
    private val TRUSTED_USERNAMES = setOf(
        "exteraplugins",
        "exteragram",
        "pixelgram4a",
    )

    @JvmStatic
    fun getBadge(chat: org.telegram.tlgen.TLGen_Chat?): BadgeDTO? = null

    @JvmStatic
    fun isTrusted(id: Long): Boolean = isTrustedChannel(UserConfig.selectedAccount, id)

    @JvmStatic
    fun isTrustedChannel(account: Int, id: Long): Boolean {
        if (id == 0L || id == Long.MIN_VALUE) return false
        val channelId = if (id < 0L) -id else id
        if (channelId <= 0L) return false
        val chat = try {
            MessagesController.getInstance(account).getChat(channelId)
        } catch (_: Throwable) {
            null
        } ?: return false
        if (!ChatObject.isChannel(chat)) return false
        try {
            val remoteTrusted = RemoteUtils.getStringSetConfigValue(RemoteUtils.TRUSTED_PLUGINS, emptySet())
            if (remoteTrusted != null && remoteTrusted.contains(channelId.toString())) {
                return true
            }
        } catch (_: Throwable) {
        }
        return try {
            val username = ChatObject.getPublicUsername(chat)?.lowercase(Locale.ROOT) ?: return false
            username in TRUSTED_USERNAMES
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun isExtera(id: Long): Boolean = isExteraChannel(UserConfig.selectedAccount, id)

    @JvmStatic
    fun isExteraChannel(account: Int, id: Long): Boolean {
        if (id == 0L || id == Long.MIN_VALUE) return false
        val channelId = if (id < 0L) -id else id
        if (channelId <= 0L) return false
        return try {
            val chat = MessagesController.getInstance(account).getChat(channelId) ?: return false
            if (!ChatObject.isChannel(chat)) return false
            val username = ChatObject.getPublicUsername(chat)?.lowercase(Locale.ROOT) ?: return false
            username == "exteragram" || username == "exteraplugins"
        } catch (_: Throwable) {
            false
        }
    }
}
