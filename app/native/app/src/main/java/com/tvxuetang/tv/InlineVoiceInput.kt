package com.tvxuetang.tv

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.webkit.WebView
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * 手机/平板答题页内直接语音作答：不跳转新页面，结果通过 window.SOTV_VOICE_STATE 回传到输入框。
 * 优先走家长配置的 DeepSeek 录音识别（受 LocalOnlyGuard 约束）；未配置时走系统进程内 SpeechRecognizer。
 */
object InlineVoiceInput {
    const val REQ_RECORD_AUDIO = 9412

    private val main = Handler(Looper.getMainLooper())
    private var targetWeb = WeakReference<WebView>(null)
    private var capture: VoiceCapture.Session? = null
    private var recognizer: SpeechRecognizer? = null
    private var pendingLang: String? = null

    fun toggle(context: Context, web: WebView, language: String) {
        main.post {
            val activeCapture = capture
            if (activeCapture != null && activeCapture.active) {
                activeCapture.stop()
                push(web, "checking", "")
                return@post
            }
            val activeRecognizer = recognizer
            if (activeRecognizer != null) {
                try { activeRecognizer.stopListening() } catch (_: Exception) { }
                push(web, "checking", "")
                return@post
            }
            targetWeb = WeakReference(web)
            val lang = SpeechReader.recognitionLanguage(language)
            if (Build.VERSION.SDK_INT >= 23 &&
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                if (context is Activity) {
                    pendingLang = lang
                    context.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
                } else {
                    push(web, "error", "Grant the microphone permission in system settings first")
                }
                return@post
            }
            startCapture(context, web, lang)
        }
    }

    fun onPermissionResult(activity: Activity, requestCode: Int, grantResults: IntArray): Boolean {
        if (requestCode != REQ_RECORD_AUDIO) return false
        val web = targetWeb.get()
        val lang = pendingLang ?: "en-US"
        pendingLang = null
        if (web == null) return true
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startCapture(activity, web, lang)
        } else {
            push(web, "error", "Microphone permission not granted - use the keyboard's voice button instead")
        }
        return true
    }

    fun cancel() {
        main.post {
            pendingLang = null
            capture?.cancel()
            capture = null
            releaseRecognizer()
            targetWeb.get()?.let { push(it, "idle", "") }
        }
    }

    private fun startCapture(context: Context, web: WebView, language: String) {
        val key = try { SpeechReader.recognizeKey(DeviceRuntime.store) } catch (_: Exception) { "" }
        if (key.isNotEmpty()) {
            val session = VoiceCapture.Session(
                key,
                onState = { st -> push(web, st, "") },
                onResult = { value ->
                    capture = null
                    push(web, "result", value)
                },
                onError = { msg ->
                    capture = null
                    push(web, "error", msg)
                }
            )
            if (session.start()) {
                capture = session
                return
            }
        }
        startSystemRecognizer(context.applicationContext, web, language)
    }

    private fun startSystemRecognizer(appContext: Context, web: WebView, language: String) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            push(web, "error", "This device has no built-in speech recognition - use the keyboard's voice button")
            return
        }
        releaseRecognizer()
        val sr = try { SpeechRecognizer.createSpeechRecognizer(appContext) } catch (_: Exception) { null }
        if (sr == null) {
            push(web, "error", "Speech recognition failed to start - use the keyboard's voice button")
            return
        }
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = push(web, "recording", "")
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = push(web, "checking", "")
            override fun onError(error: Int) {
                releaseRecognizer()
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Please say it again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Grant the microphone permission first"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error. Please try again."
                    else -> "Speech recognition is unavailable - use the keyboard's voice button"
                }
                push(web, "error", msg)
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                releaseRecognizer()
                if (text.isBlank()) push(web, "error", "Didn't catch that. Please say it again.")
                else push(web, "result", text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) push(web, "partial", text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try {
            push(web, "recording", "")
            sr.startListening(intent)
        } catch (_: Exception) {
            releaseRecognizer()
            push(web, "error", "Couldn't start speech recognition - use the keyboard's voice button")
        }
    }

    private fun releaseRecognizer() {
        val sr = recognizer ?: return
        recognizer = null
        try { sr.cancel() } catch (_: Exception) { }
        try { sr.destroy() } catch (_: Exception) { }
    }

    private fun push(web: WebView, status: String, text: String) {
        val s = JSONObject.quote(status)
        val t = JSONObject.quote(text)
        main.post {
            try { web.evaluateJavascript("window.SOTV_VOICE_STATE&&SOTV_VOICE_STATE($s,$t)", null) } catch (_: Throwable) { }
        }
    }
}
