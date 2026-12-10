package com.shahzad.intelligentai

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer

/** Prefer private on-device speech recognition when the Android device exposes it. */
internal object SpeechRecognizerPolicy {
    fun shouldUseOnDevice(apiLevel: Int, onDeviceAvailable: Boolean): Boolean =
        apiLevel >= 33 && onDeviceAvailable

    fun create(context: Context): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null
        val onDeviceAvailable = Build.VERSION.SDK_INT >= 33 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        return if (shouldUseOnDevice(Build.VERSION.SDK_INT, onDeviceAvailable)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }
}
