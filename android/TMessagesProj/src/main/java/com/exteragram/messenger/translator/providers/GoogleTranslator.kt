package com.exteragram.messenger.translator.providers

import com.exteragram.messenger.translator.core.HttpTranslator

class GoogleTranslator : HttpTranslator() {
    companion object {
        private val INSTANCE = GoogleTranslator()

        @JvmStatic
        fun getInstance(): GoogleTranslator = INSTANCE
    }
}
