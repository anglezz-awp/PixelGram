/*
 * Compatibility configuration backing store for the plugin system and catalog.
 */

package com.exteragram.messenger

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.AndroidUtilities
import androidx.core.content.edit

object TabIconsMode {
    const val ICONS_AND_TITLES = 0
    const val TITLES_ONLY = 1
    const val ICONS_ONLY = 2
}

val PLACEHOLDERS: Array<String> = arrayOf(
    "https://github.com/exteraSquad/exteraGram",
)

var preferences: SharedPreferences
    get() = ExteraConfig.preferences
    set(_) {}

var editor: SharedPreferences.Editor
    get() = ExteraConfig.editor
    set(_) {}

var pluginsEngine: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsEngine", true)
    set(value) = ExteraConfig.editor.putBoolean("pluginsEngine", value).apply()

var pluginsDevMode: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsDevMode", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsDevMode", value).apply()

var pluginsCompactView: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsCompactView", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsCompactView", value).apply()

var pluginsDisableArtOpts: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsDisableArtOpts", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsDisableArtOpts", value).apply()

var pluginsSafeMode: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsSafeMode", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsSafeMode", value).apply()

var pluginsStaticAnalysis: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsStaticAnalysis", true)
    set(value) = ExteraConfig.editor.putBoolean("pluginsStaticAnalysis", value).apply()

var pluginsUnknownSources: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsUnknownSources", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsUnknownSources", value).apply()

var pluginsPySdkAutoUpdate: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsPySdkAutoUpdate", true)
    set(value) = ExteraConfig.editor.putBoolean("pluginsPySdkAutoUpdate", value).apply()

var pluginsPySdkBetaVersions: Boolean
    get() = ExteraConfig.preferences.getBoolean("pluginsPySdkBetaVersions", false)
    set(value) = ExteraConfig.editor.putBoolean("pluginsPySdkBetaVersions", value).apply()

var pinnedPlugins: Set<String>
    get() = ExteraConfig.preferences.getStringSet("pinnedPlugins", emptySet()) ?: emptySet()
    set(value) = ExteraConfig.editor.putStringSet("pinnedPlugins", HashSet(value)).apply()

var sdkUpdateScheduleTimestamp: Long
    get() = ExteraConfig.preferences.getLong("sdkUpdateScheduleTimestamp", 0L)
    set(value) = ExteraConfig.editor.putLong("sdkUpdateScheduleTimestamp", value).apply()

var sectionsSeparatedHeaders: Boolean
    get() = ExteraConfig.preferences.getBoolean("sectionsSeparatedHeaders", false)
    set(value) = ExteraConfig.editor.putBoolean("sectionsSeparatedHeaders", value).apply()

var squareFab: Boolean
    get() = ExteraConfig.preferences.getBoolean("squareFab", false)
    set(value) = ExteraConfig.editor.putBoolean("squareFab", value).apply()

@JvmOverloads
fun getAvatarCorners(size: Float, px: Boolean = false, forum: Boolean = false): Int {
    val corners = if (forum) 8f else size / 2f
    return if (px) corners.toInt() else AndroidUtilities.dp(corners)
}

fun getSectionRadiusDp(): Float = 16f

object ExteraConfig {
    @JvmStatic
    val GSON: Gson = Gson()

    @JvmStatic
    val preferences: SharedPreferences by lazy {
        ApplicationLoader.applicationContext.getSharedPreferences("exteraconfig", Context.MODE_PRIVATE)
    }

    @JvmStatic
    val editor: SharedPreferences.Editor
        get() = preferences.edit()

    @JvmStatic
    val doNotMarkAsNew: MutableSet<String> by lazy {
        val raw = preferences.getString("doNotMarkAsNew", null)
        if (raw.isNullOrEmpty()) mutableSetOf()
        else try {
            GSON.fromJson(raw, object : TypeToken<MutableSet<String>>() {}.type) ?: mutableSetOf()
        } catch (_: Throwable) {
            mutableSetOf()
        }
    }

    @JvmStatic
    val newFeaturesShowedAt: MutableMap<String, Long> by lazy {
        val raw = preferences.getString("newFeaturesShowedAt", null)
        if (raw.isNullOrEmpty()) mutableMapOf()
        else try {
            GSON.fromJson(raw, object : TypeToken<MutableMap<String, Long>>() {}.type) ?: mutableMapOf()
        } catch (_: Throwable) {
            mutableMapOf()
        }
    }

    @JvmStatic
    fun getApiBotInfo(): android.util.Pair<Long, String> = android.util.Pair(0L, "")

    @JvmStatic
    fun getNewChatHeaderStyle(): Boolean = false

    @JvmStatic
    fun getTitleText(): Int = 0

    @JvmStatic
    fun getAvatarCorners(size: Float, px: Boolean, forum: Boolean): Int =
        com.exteragram.messenger.getAvatarCorners(size, px, forum)

    @JvmStatic
    fun getAvatarCorners(size: Float): Int =
        com.exteragram.messenger.getAvatarCorners(size, false, false)

    @JvmStatic
    var pluginsEngine: Boolean
        get() = com.exteragram.messenger.pluginsEngine
        set(value) { com.exteragram.messenger.pluginsEngine = value }

    @JvmStatic
    var pluginsDevMode: Boolean
        get() = com.exteragram.messenger.pluginsDevMode
        set(value) { com.exteragram.messenger.pluginsDevMode = value }

    @JvmStatic
    var pluginsSafeMode: Boolean
        get() = com.exteragram.messenger.pluginsSafeMode
        set(value) { com.exteragram.messenger.pluginsSafeMode = value }

    @JvmStatic
    var pluginsCompactView: Boolean
        get() = com.exteragram.messenger.pluginsCompactView
        set(value) { com.exteragram.messenger.pluginsCompactView = value }

    @JvmStatic
    var pluginsDisableArtOpts: Boolean
        get() = com.exteragram.messenger.pluginsDisableArtOpts
        set(value) { com.exteragram.messenger.pluginsDisableArtOpts = value }

    @JvmStatic
    var pluginsStaticAnalysis: Boolean
        get() = com.exteragram.messenger.pluginsStaticAnalysis
        set(value) { com.exteragram.messenger.pluginsStaticAnalysis = value }

    @JvmStatic
    var pluginsUnknownSources: Boolean
        get() = com.exteragram.messenger.pluginsUnknownSources
        set(value) { com.exteragram.messenger.pluginsUnknownSources = value }

    @JvmStatic
    var pluginsPySdkAutoUpdate: Boolean
        get() = com.exteragram.messenger.pluginsPySdkAutoUpdate
        set(value) { com.exteragram.messenger.pluginsPySdkAutoUpdate = value }

    @JvmStatic
    var pluginsPySdkBetaVersions: Boolean
        get() = com.exteragram.messenger.pluginsPySdkBetaVersions
        set(value) { com.exteragram.messenger.pluginsPySdkBetaVersions = value }

    @JvmStatic
    var pinnedPlugins: Set<String>
        get() = com.exteragram.messenger.pinnedPlugins
        set(value) { com.exteragram.messenger.pinnedPlugins = value }

    @JvmStatic
    fun clearPluginCrashFlag() {
        preferences.edit { remove("had_crash").remove("crashed_plugin_id") }
    }
}
