package com.exteragram.messenger.security

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import org.telegram.ui.ActionBar.AlertDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SensitiveRequestSwitch {
    const val STATE_DISABLED = 0
    const val STATE_PENDING = 1
    const val STATE_ENFORCED = 2

    private const val PREF_STATE = "sensitive_req_state"
    private const val PREF_DISABLE_AT = "sensitive_req_disable_at"
    private const val GRACE_MS = 24L * 60L * 60L * 1000L

    private val prefs: SharedPreferences by lazy {
        ApplicationLoader.applicationContext.getSharedPreferences("pixelgram_security", Context.MODE_PRIVATE)
    }

    private fun isRu(): Boolean {
        val lang = LocaleController.getInstance().currentLocale?.language ?: return false
        return lang == "ru" || lang == "be" || lang == "uk" || lang == "kk"
    }

    @JvmStatic
    fun getState(): Int {
        val state = prefs.getInt(PREF_STATE, STATE_ENFORCED)
        if (state == STATE_PENDING) {
            val disableAt = prefs.getLong(PREF_DISABLE_AT, 0L)
            if (disableAt > 0L && System.currentTimeMillis() >= disableAt) {
                prefs.edit { putInt(PREF_STATE, STATE_DISABLED).remove(PREF_DISABLE_AT) }
                return STATE_DISABLED
            }
        }
        return state
    }

    @JvmStatic
    fun formatDisableAt(): String {
        val ts = prefs.getLong(PREF_DISABLE_AT, 0L)
        if (ts <= 0L) return ""
        return SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date(ts))
    }

    @JvmStatic
    fun enforce() {
        prefs.edit { putInt(PREF_STATE, STATE_ENFORCED).remove(PREF_DISABLE_AT) }
    }

    @JvmStatic
    fun requestDisable(activity: Activity?, onDone: Runnable?) {
        if (activity == null) {
            prefs.edit { putInt(PREF_STATE, STATE_PENDING).putLong(PREF_DISABLE_AT, System.currentTimeMillis() + GRACE_MS) }
            onDone?.run()
            return
        }
        val ru = isRu()
        AlertDialog.Builder(activity)
            .setTitle(if (ru) "Подтверждение" else "Confirm")
            .setMessage(
                if (ru) "Отключить подтверждение важных действий плагинов через 24 часа?"
                else "Disable confirmation for sensitive plugin requests in 24 hours?"
            )
            .setPositiveButton(if (ru) "Отключить" else "Disable") { _, _ ->
                prefs.edit { putInt(PREF_STATE, STATE_PENDING).putLong(PREF_DISABLE_AT, System.currentTimeMillis() + GRACE_MS) }
                onDone?.run()
            }
            .setNegativeButton(if (ru) "Отмена" else "Cancel", null)
            .show()
    }
}
