package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.ChatLanguageMode
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAssistant"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiAssistantService(
    private val appContext: Context? = null,
) {

    private fun buildSystemInstruction(languageMode: ChatLanguageMode): Content {
        val languageDirective = when (languageMode) {
            ChatLanguageMode.KURDISH_SORANI ->
                "Always reply in fluent, natural Kurdish Sorani (کوردیی سۆرانی) using proper Arabic-based Sorani orthography (ئ، پ، چ، ژ، ڤ، گ، ڵ، ڕ، ۆ، ێ، هـ) unless the user explicitly asks for a translation or code."
            ChatLanguageMode.ARABIC ->
                "Always reply in clear, eloquent Modern Standard Arabic (العربية الفصحى) unless the user explicitly asks for another language or code."
            ChatLanguageMode.ENGLISH ->
                "Always reply in clear, articulate English unless the user explicitly asks for another language."
            ChatLanguageMode.AUTO ->
                "Detect the user's language automatically and respond in the exact same language: fluent Kurdish Sorani (کوردیی سۆرانی with proper ئ، پ، چ، ژ، ڤ، گ، ڵ، ڕ، ۆ، ێ characters), eloquent Arabic (العربية), or English."
        }

        return content {
            text(
                """
                You are Open Avrest AI, a premier, intelligent, helpful, and thoughtful AI assistant.
                Multilingual mastery: You have native-level fluency in Kurdish Sorani (کوردیی سۆرانی), Arabic (العربية), and English.
                $languageDirective
                Context & Vision: Remember and build upon prior messages in the conversation, and carefully analyze any attached images with accurate observations.
                Formatting: Use clean Markdown headings, concise bullet points, and fenced code blocks where helpful. Be accurate, honest when uncertain, and never fabricate facts.
                """.trimIndent()
            )
        }
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        languageMode: ChatLanguageMode,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = buildSystemInstruction(languageMode),
    )

    private val autoPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.AUTO) }
    private val autoFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.AUTO) }

    private val soraniPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.KURDISH_SORANI) }
    private val soraniFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.KURDISH_SORANI) }

    private val arabicPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.ARABIC) }
    private val arabicFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.ARABIC) }

    private val englishPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.ENGLISH) }
    private val englishFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.ENGLISH) }

    private fun modelPairFor(mode: ChatLanguageMode): Pair<GenerativeModel, GenerativeModel> = when (mode) {
        ChatLanguageMode.AUTO -> autoPrimary to autoFallback
        ChatLanguageMode.KURDISH_SORANI -> soraniPrimary to soraniFallback
        ChatLanguageMode.ARABIC -> arabicPrimary to arabicFallback
        ChatLanguageMode.ENGLISH -> englishPrimary to englishFallback
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        onBeforeFallback: () -> Unit,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        onBeforeFallback()
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        history: List<Content>,
        userPrompt: String,
        attachedBitmap: Bitmap?,
        languageMode: ChatLanguageMode,
        onAccumulatedText: (String) -> Unit,
    ): String {
        val ctx = appContext
        if (ctx != null && (!BuildConfig.HAS_GOOGLE_SERVICES || FirebaseApp.getApps(ctx).isEmpty())) {
            throw IllegalStateException(
                "Gemini AI backend is not configured in this build (google-services.json missing)."
            )
        }
        val (primary, fallback) = modelPairFor(languageMode)
        val userTurnContent = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            val effectivePrompt = userPrompt.ifBlank {
                "Analyze this image in detail and explain what you see."
            }
            text(effectivePrompt)
        }

        val fullReply = runWithFallback(
            primary = primary,
            fallback = fallback,
            onBeforeFallback = { onAccumulatedText("") },
        ) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(userTurnContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onAccumulatedText(accumulated.toString())
                }
            }
            accumulated.toString()
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Received chat reply (${fullReply.length} chars)")
        }
        return fullReply
    }
}
