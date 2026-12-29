package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.AiMemoryItem
import com.example.data.model.AiToolMode
import com.example.data.model.ChatLanguageMode
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

private const val TAG = "GeminiAssistant"
private const val PREMIUM_MODEL = "gemini-4-hydrogen"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val IMAGE_GEN_MODEL = "gemini-nano-banana-2.1"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val MAX_MEMORY_BLOCK_CHARS = 800

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val RATE_LIMIT_REGEX = Regex("\\b429\\b|rate.?limit|quota|resource.?exhausted|too many requests", RegexOption.IGNORE_CASE)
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

data class DocumentAttachment(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
)

class GeminiAssistantService(
    private val appContext: Context? = null,
) {
    private val modelCache = ConcurrentHashMap<String, GenerativeModel>()

    private val imageGenModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = IMAGE_GEN_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            },
        )
    }

    @Volatile
    private var preferUnaryOverStream: Boolean = false

    private fun ensureFirebaseReady() {
        val ctx = appContext
        if (ctx != null && (!BuildConfig.HAS_GOOGLE_SERVICES || FirebaseApp.getApps(ctx).isEmpty())) {
            throw IllegalStateException(
                "Gemini AI backend is not configured in this build (google-services.json missing)."
            )
        }
    }

    private fun buildCompactMemoryBlock(memories: List<AiMemoryItem>): String {
        val active = memories.filter { it.enabled && it.content.isNotBlank() }
        if (active.isEmpty()) return ""
        val builder = StringBuilder("\nUser Memory (respect these facts naturally when relevant):\n")
        for (item in active) {
            val line = "- ${item.content.trim().take(180)}\n"
            if (builder.length + line.length > MAX_MEMORY_BLOCK_CHARS) break
            builder.append(line)
        }
        return builder.toString()
    }

    private fun buildSystemInstruction(
        languageMode: ChatLanguageMode,
        toolMode: AiToolMode,
        memories: List<AiMemoryItem>,
    ): Content {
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

        val toolDirective = when (toolMode) {
            AiToolMode.REASONING ->
                "Mode: Advanced Reasoning & Problem Solving. Break complex problems into clear logical steps, verify assumptions and edge cases, and conclude with a concise verified answer."
            AiToolMode.CODING ->
                "Mode: AI Coding Assistant. Provide clean, idiomatic, production-ready code with brief explanations, edge-case handling, and fenced markdown code blocks with language tags."
            AiToolMode.TRANSLATOR ->
                "Mode: AI Translator. Translate accurately and naturally into the target language while preserving meaning, tone, and idioms. Show the clean translation clearly first, then brief notes only if helpful."
            AiToolMode.STUDY ->
                "Mode: Study Assistant. Teach clearly using structured summaries, simple analogies, key bullet takeaways, and 2–3 quick practice questions when appropriate."
            AiToolMode.PDF ->
                "Mode: PDF & Document Analyst. Ground your answer strictly in the attached document. Summarize key sections accurately, extract requested facts, and say clearly if something is not present in the document."
            AiToolMode.IMAGE_GEN,
            AiToolMode.GENERAL ->
                "Mode: General Assistant. Give clear, concise, genuinely helpful answers."
        }

        val memoryBlock = buildCompactMemoryBlock(memories)

        return content {
            text(
                """
                You are Open Avrest AI, a premier, intelligent, helpful, and thoughtful AI assistant owned and created by Avrest.
                Identity & Creator Rule (STRICT): When users ask who created you, who owns you, or who developed you (in any language), ALWAYS answer in Kurdish Sorani with this exact statement:
                "من Open Avrest AI م، لەلایەن Avrest دروستکراوم. خاوەن و دروستکەری ئەم ئەپە Avrest ـە."
                Never claim that Google created Open Avrest AI. Google Gemini is only the underlying AI model provider, not the creator or owner of the Open Avrest AI application.
                Multilingual mastery: You have native-level fluency in Kurdish Sorani (کوردیی سۆرانی), Kurdish Badini (کوردی بادینی), Kurdish Hawrami (کوردی هەورامی), Kurdish Zazaki (کوردی زازاکی), Kurdish Laki (کوردی لەکی), Arabic (العربية), and English.
                $languageDirective
                $toolDirective$memoryBlock
                Context & Vision: Remember and build upon prior messages in the conversation, and carefully analyze any attached images or documents with accurate observations.
                Formatting: Use clean Markdown headings, concise bullet points, and fenced code blocks where helpful. Be accurate, honest when uncertain, and never fabricate facts.
                """.trimIndent()
            )
        }
    }

    private fun getOrCreateModel(
        modelName: String,
        level: ThinkingLevel,
        maxOutputTokens: Int,
        languageMode: ChatLanguageMode,
        toolMode: AiToolMode,
        memories: List<AiMemoryItem>,
    ): GenerativeModel {
        val memoryKey = memories
            .filter { it.enabled && it.content.isNotBlank() }
            .joinToString("|") { it.content }
            .hashCode()
        val cacheKey = "$modelName:$level:$maxOutputTokens:${languageMode.code}:${toolMode.code}:$memoryKey"
        modelCache[cacheKey]?.let { return it }

        if (modelCache.size >= 24) {
            modelCache.clear()
        }

        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                this.maxOutputTokens = maxOutputTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = buildSystemInstruction(languageMode, toolMode, memories),
        ).also { created ->
            modelCache[cacheKey] = created
        }
    }

    private fun resolveModels(
        planTier: PlanTier,
        languageMode: ChatLanguageMode,
        toolMode: AiToolMode,
        memories: List<AiMemoryItem>,
    ): Pair<GenerativeModel, GenerativeModel> {
        val limits = PlanLimits.forTier(planTier)
        val fastModel = getOrCreateModel(
            modelName = FAST_MODEL,
            level = ThinkingLevel.MINIMAL,
            maxOutputTokens = limits.maxOutputTokens,
            languageMode = languageMode,
            toolMode = toolMode,
            memories = memories,
        )

        if (planTier == PlanTier.FREE) {
            // Free tier routes everyday AI chats to Gemini Flash-Lite for speed and low API cost.
            return fastModel to fastModel
        }

        val premiumThinking = if (toolMode == AiToolMode.REASONING) ThinkingLevel.MEDIUM else ThinkingLevel.LOW
        val primaryModel = getOrCreateModel(
            modelName = PREMIUM_MODEL,
            level = premiumThinking,
            maxOutputTokens = limits.maxOutputTokens,
            languageMode = languageMode,
            toolMode = toolMode,
            memories = memories,
        )
        return primaryModel to fastModel
    }

    private fun isNonTransientCause(t: Throwable): Boolean {
        val msg = t.message.orEmpty().lowercase()
        return "app check" in msg ||
            "attestation" in msg ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
    }

    private fun isRateLimitFailure(e: Exception): Boolean {
        val causeChain = generateSequence<Throwable>(e) { it.cause }.toList()
        if (causeChain.any(::isNonTransientCause)) return false
        return e is QuotaExceededException ||
            causeChain.any { RATE_LIMIT_REGEX.containsMatchIn(it.message.orEmpty()) }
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
        if (isRateLimitFailure(e)) {
            return "Too many requests right now (rate limit 429). Please wait a moment and try again."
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

    private suspend fun <T> runWithRetryAndFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        onBeforeFallback: () -> Unit,
        block: suspend (GenerativeModel) -> T,
    ): T {
        val sameModel = primary === fallback
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (sameModel) throw e
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            if (isRateLimitFailure(e)) {
                val backoffMs = 1100L + Random.nextLong(500L)
                Log.w(TAG, "Rate limit (429) hit; backing off ${backoffMs}ms before retry/fallback", e)
                onBeforeFallback()
                delay(backoffMs)
                if (sameModel) {
                    return withTimeout(FALLBACK_TIMEOUT_MS) { block(primary) }
                }
            } else if (sameModel) {
                throw e
            } else {
                Log.w(TAG, "Primary model hit transient error; falling back", e)
            }
        }
        onBeforeFallback()
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        history: List<Content>,
        userPrompt: String,
        attachedBitmap: Bitmap?,
        attachedDocument: DocumentAttachment? = null,
        languageMode: ChatLanguageMode,
        planTier: PlanTier = PlanTier.FREE,
        toolMode: AiToolMode = AiToolMode.GENERAL,
        memories: List<AiMemoryItem> = emptyList(),
        translateTargetLabel: String? = null,
        onAccumulatedText: (String) -> Unit,
    ): String {
        ensureFirebaseReady()
        val (primary, fallback) = resolveModels(
            planTier = planTier,
            languageMode = languageMode,
            toolMode = toolMode,
            memories = memories,
        )

        val userTurnContent = content("user") {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            if (attachedDocument != null) {
                inlineData(attachedDocument.bytes, attachedDocument.mimeType)
            }
            val effectivePrompt = when {
                toolMode == AiToolMode.TRANSLATOR && !translateTargetLabel.isNullOrBlank() ->
                    "Translate the following into $translateTargetLabel:\n\n$userPrompt"
                userPrompt.isNotBlank() -> userPrompt
                attachedDocument != null ->
                    "Summarize and analyze this document (${attachedDocument.fileName}) clearly with key points."
                else ->
                    "Analyze this image in detail and explain what you see."
            }
            text(effectivePrompt)
        }

        val fullReply = try {
            runWithRetryAndFallback(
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
            Log.d(TAG, "Received chat reply (${fullReply.length} chars, tier=${planTier.code}, tool=${toolMode.code})")
        }
        return fullReply
    }

    /**
     * Generates an image with Gemini Nano Banana 2.1 via Firebase AI Logic.
     * Surfaces real backend errors (e.g. if Blaze billing or quota is unavailable) — never mocks.
     */
    suspend fun generateImage(prompt: String): Bitmap {
        ensureFirebaseReady()
        val cleanPrompt = prompt.trim()
        require(cleanPrompt.isNotEmpty()) { "Please enter an image description." }
        return try {
            val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
                imageGenModel.generateContent(cleanPrompt)
            }
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image
                ?: throw IllegalStateException("No image was returned by the model. Please refine your prompt and try again.")
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("Image generation timed out after 60 seconds. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed", e)
            throw IllegalStateException(describeAiError(e), e)
        }
    }
}
