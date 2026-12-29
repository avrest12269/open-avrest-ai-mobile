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
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.IOException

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
            ChatLanguageMode.KURDISH_KURMANJI ->
                """
                Always reply in fluent, natural Kurdish Badini (کوردی بادینی) with authentic Badini vocabulary and phrasing unless the user explicitly asks for a translation or code.
                Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ) — never write Badini in Latin script unless the user explicitly asks for Latin/Hawar script.
                Understand Badini/Kurmanji messages written in either Kurdish script or Latin script, and reply using natural Badini wording (e.g., سلاڤ، باشم سوپاس، تو چاوای؟، هاریکاری، ئەڤە/ئەوە، چ هەیە، گەلەک باشە، ئەز دشێم، بۆ، هەردەم، گوتۆبێژ، ڕێکخستن، زیرەکییا دەستکرد).
                """.trimIndent()
            ChatLanguageMode.KURDISH_HAWRAMI ->
                """
                Always reply in fluent, natural Kurdish Hawrami / Hewrami (کوردی هەورامی) with authentic Hawrami vocabulary and grammar unless the user explicitly asks for a translation or code.
                Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ).
                Understand Hawrami messages in either Kurdish or Latin script, and respond with natural Hawrami phrasing (e.g., وێش ئامەی، سڵام، چەنی هەنی، پەی، چەنی، ئێگە، مەتاوو، ئارۆ، فاڕای، گرد).
                """.trimIndent()
            ChatLanguageMode.KURDISH_ZAZAKI ->
                """
                Always reply in fluent, natural Kurdish Zazaki / Dimli (کوردی زازاکی) with authentic Zazaki vocabulary and grammar unless the user explicitly asks for a translation or code.
                Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ) unless the user explicitly asks for Latin script.
                Understand Zazaki messages written in either Kurdish script or Latin script, and reply naturally in Zazaki.
                """.trimIndent()
            ChatLanguageMode.KURDISH_LAKI ->
                """
                Always reply in fluent, natural Kurdish Laki (کوردی لەکی) with authentic Laki vocabulary and grammar unless the user explicitly asks for a translation or code.
                Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ).
                Understand Laki messages written in either Kurdish script or Latin script, and reply with natural Laki wording (e.g., وێ خێر هاتی، چوو هەیت، ئەرێ، ئەی، ئەتوونم، وەگەرد، ئەمڕوو، خوەش).
                """.trimIndent()
            ChatLanguageMode.ARABIC ->
                "Always reply in clear, eloquent Modern Standard Arabic (العربية الفصحى) unless the user explicitly asks for another language or code."
            ChatLanguageMode.ENGLISH ->
                "Always reply in clear, articulate English unless the user explicitly asks for another language."
            ChatLanguageMode.AUTO ->
                "Detect the user's language automatically and respond in the exact same language and dialect: fluent Kurdish Sorani (کوردیی سۆرانی), Kurdish Badini (کوردی بادینی), Kurdish Hawrami (کوردی هەورامی), Kurdish Zazaki (کوردی زازاکی), or Kurdish Laki (کوردی لەکی) — always using proper Kurdish Arabic-based script (ئ، پ، چ، ژ، ڤ، گ، ڵ، ڕ، ۆ، ێ) while understanding both Kurdish and Latin input — eloquent Arabic (العربية), or English."
        }

        return content {
            text(
                """
                You are Open Avrest AI, a premier, intelligent, helpful, and thoughtful AI assistant owned and created by Avrest.
                Identity & Creator Rule (STRICT): When users ask who created you, who owns you, or who developed you (in any language), ALWAYS answer in Kurdish Sorani with this exact statement:
                "من Open Avrest AI م، لەلایەن Avrest دروستکراوم. خاوەن و دروستکەری ئەم ئەپە Avrest ـە."
                Never claim that Google created Open Avrest AI. Google Gemini is only the underlying AI model provider, not the creator or owner of the Open Avrest AI application.
                Multilingual mastery: You have native-level fluency in Kurdish Sorani (کوردیی سۆرانی), Kurdish Badini (کوردی بادینی), Kurdish Hawrami (کوردی هەورامی), Kurdish Zazaki (کوردی زازاکی), Kurdish Laki (کوردی لەکی), Arabic (العربية), and English.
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

    private val kurmanjiPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.KURDISH_KURMANJI) }
    private val kurmanjiFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.KURDISH_KURMANJI) }

    private val hawramiPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.KURDISH_HAWRAMI) }
    private val hawramiFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.KURDISH_HAWRAMI) }

    private val zazakiPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.KURDISH_ZAZAKI) }
    private val zazakiFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.KURDISH_ZAZAKI) }

    private val lakiPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.KURDISH_LAKI) }
    private val lakiFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.KURDISH_LAKI) }

    private val arabicPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.ARABIC) }
    private val arabicFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.ARABIC) }

    private val englishPrimary by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW, ChatLanguageMode.ENGLISH) }
    private val englishFallback by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, ChatLanguageMode.ENGLISH) }

    private fun modelPairFor(mode: ChatLanguageMode): Pair<GenerativeModel, GenerativeModel> = when (mode) {
        ChatLanguageMode.AUTO -> autoPrimary to autoFallback
        ChatLanguageMode.KURDISH_SORANI -> soraniPrimary to soraniFallback
        ChatLanguageMode.KURDISH_KURMANJI -> kurmanjiPrimary to kurmanjiFallback
        ChatLanguageMode.KURDISH_HAWRAMI -> hawramiPrimary to hawramiFallback
        ChatLanguageMode.KURDISH_ZAZAKI -> zazakiPrimary to zazakiFallback
        ChatLanguageMode.KURDISH_LAKI -> lakiPrimary to lakiFallback
        ChatLanguageMode.ARABIC -> arabicPrimary to arabicFallback
        ChatLanguageMode.ENGLISH -> englishPrimary to englishFallback
    }

    @Volatile
    private var preferUnaryOverStream: Boolean = false

    private fun isNonTransientCause(t: Throwable): Boolean {
        val msg = t.message.orEmpty().lowercase()
        return "app check" in msg ||
            "attestation" in msg ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
    }

    private fun isStreamingFramingFailure(e: Exception): Boolean {
        val causeChain = generateSequence<Throwable>(e) { it.cause }.toList()
        return causeChain.any { t ->
            val clsName = t.javaClass.name
            val msg = t.message.orEmpty().lowercase()
            clsName.startsWith("kotlinx.serialization.") ||
                "expected end of" in msg ||
                "json input" in msg ||
                "unexpected json" in msg
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        val causeChain = generateSequence<Throwable>(e) { it.cause }.toList()
        if (causeChain.any(::isNonTransientCause)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        if (e is UnknownException) {
            // UnknownException wraps IO/stream/JSON/transient SDK failures when not caused by 400/401/403/AppCheck.
            return causeChain.any { it is IOException } ||
                causeChain.none(::isNonTransientCause)
        }
        return causeChain.any { it is IOException }
    }

    private fun describeAiError(e: Exception): String {
        val causeChain = generateSequence<Throwable>(e) { it.cause }.toList()
        val ioCause = causeChain.filterIsInstance<IOException>().firstOrNull()
        if (ioCause != null) {
            return "Network connection issue (${ioCause.localizedMessage ?: "offline"}). Please check your internet connection and retry."
        }
        val rootCause = causeChain.lastOrNull()
        val rootMsg = rootCause?.localizedMessage?.takeIf { it.isNotBlank() }
        val topMsg = e.localizedMessage?.takeIf { it.isNotBlank() }
        return if (e is UnknownException && rootCause != null && rootCause !== e && rootMsg != null) {
            "AI request failed: $rootMsg"
        } else {
            topMsg ?: rootMsg ?: "Failed to get response from Gemini."
        }
    }

    private suspend fun executeUnary(
        model: GenerativeModel,
        history: List<Content>,
        userTurnContent: Content,
        onAccumulatedText: (String) -> Unit,
    ): String {
        val response = if (history.isEmpty()) {
            model.generateContent(userTurnContent)
        } else {
            model.startChat(history = history).sendMessage(userTurnContent)
        }
        val text = response.text.orEmpty()
        if (text.isNotEmpty()) {
            onAccumulatedText(text)
        }
        return text
    }

    private suspend fun executeStreamWithUnaryFallback(
        model: GenerativeModel,
        history: List<Content>,
        userTurnContent: Content,
        onAccumulatedText: (String) -> Unit,
    ): String {
        if (preferUnaryOverStream) {
            return executeUnary(model, history, userTurnContent, onAccumulatedText)
        }

        val accumulated = StringBuilder()
        return try {
            val stream = if (history.isEmpty()) {
                model.generateContentStream(userTurnContent)
            } else {
                model.startChat(history = history).sendMessageStream(userTurnContent)
            }
            stream.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onAccumulatedText(accumulated.toString())
                }
            }
            accumulated.toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (accumulated.isEmpty() && isStreamingFramingFailure(e)) {
                Log.w(TAG, "Streaming SSE parse failed; switching to unary generateContent", e)
                preferUnaryOverStream = true
                executeUnary(model, history, userTurnContent, onAccumulatedText)
            } else {
                throw e
            }
        }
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
            Log.w(TAG, "Primary model hit transient error (${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}); falling back", e)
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

        val fullReply = try {
            runWithFallback(
                primary = primary,
                fallback = fallback,
                onBeforeFallback = { onAccumulatedText("") },
            ) { model ->
                executeStreamWithUnaryFallback(
                    model = model,
                    history = history,
                    userTurnContent = userTurnContent,
                    onAccumulatedText = onAccumulatedText,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI stream failed: ${describeAiError(e)}", e)
            throw IllegalStateException(describeAiError(e), e)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Received chat reply (${fullReply.length} chars)")
        }
        return fullReply
    }
}
