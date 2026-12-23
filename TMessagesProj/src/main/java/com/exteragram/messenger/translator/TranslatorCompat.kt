package com.exteragram.messenger.translator

import com.exteragram.messenger.translator.providers.GoogleTranslator
import org.telegram.messenger.LocaleController

object TranslatorUtils {
    interface TranslateCallback {
        fun onSuccess(translatedText: String?)
        fun onFailed()
    }

    @JvmStatic
    fun isRestrictedLanguage(lang: String?): Boolean = false

    @JvmStatic
    fun getResolvedTargetLanguageCode(): String {
        val code = LocaleController.getInstance().currentLocaleInfo?.shortName ?: "en"
        return code.substringBefore("-").substringBefore("_").ifEmpty { "en" }
    }

    @JvmStatic
    fun getCurrentTranslator(): Any = GoogleTranslator.getInstance()

    @JvmStatic
    fun translate(text: String, fromLanguage: String?, toLanguage: String, callback: TranslateCallback) {
        callback.onSuccess(text)
    }
}

object ChatTranslator {
    @JvmStatic
    fun translate(tag: String, texts: List<String>, toLanguage: String, callback: (List<String>, Throwable?) -> Unit) {
        callback(texts, null)
    }

    @JvmStatic
    fun translate(tag: Long, texts: List<String>, toLanguage: String, callback: (List<String>, Throwable?) -> Unit) {
        callback(texts, null)
    }

    @JvmStatic
    fun translate(tag: String, texts: List<String>, toLanguage: String, translator: Any?, callback: (List<String>, Throwable?) -> Unit) {
        callback(texts, null)
    }

    @JvmStatic
    fun translate(tag: Long, texts: List<String>, toLanguage: String, translator: Any?, callback: (List<String>, Throwable?) -> Unit) {
        callback(texts, null)
    }
}
