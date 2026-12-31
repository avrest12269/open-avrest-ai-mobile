/**
 * Open Avrest AI — Firebase AI Logic Web Service (Gemini).
 * Matches the Android app's exact system instruction, Kurdish Sorani creator rule,
 * all 5 Kurdish varieties + Arabic + English, tool directives, memory injection,
 * model tiering, 429 jittered retry/fallback, multimodal image/PDF analysis, and image gen.
 */

import { MODELS } from "./config.js";
import { getPlanLimits } from "./models.js";
import { initFirebaseIfConfigured } from "./storage.js";

const MAX_MEMORY_BLOCK_CHARS = 800;
const TRANSIENT_REGEX = /\b(?:429|503|504)\b|rate.?limit|quota|resource.?exhausted|too many requests|unavailable|overloaded|deadline exceeded/i;
const NON_TRANSIENT_REGEX = /\b(?:400|401|403)\b|app check|attestation/i;

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function buildCompactMemoryBlock(memories = []) {
  const active = memories.filter((m) => m.enabled && m.content && m.content.trim());
  if (!active.length) return "";
  let block = "\nUser Memory (respect these facts naturally when relevant):\n";
  for (const item of active) {
    const line = `- ${item.content.trim().slice(0, 180)}\n`;
    if (block.length + line.length > MAX_MEMORY_BLOCK_CHARS) break;
    block += line;
  }
  return block;
}

function buildLanguageDirective(code) {
  switch (code) {
    case "ckb":
      return "Always reply in fluent, natural Kurdish Sorani (کوردیی سۆرانی) using proper Arabic-based Sorani orthography (ئ، پ، چ، ژ، ڤ، گ، ڵ، ڕ، ۆ، ێ، هـ) unless the user explicitly asks for a translation or code.";
    case "kmr":
      return [
        "Always reply in fluent, natural Kurdish Badini (کوردی بادینی) with authentic Badini vocabulary and phrasing unless the user explicitly asks for a translation or code.",
        "Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ) — never write Badini in Latin script unless the user explicitly asks for Latin/Hawar script.",
        "Understand Badini/Kurmanji messages written in either Kurdish script or Latin script, and reply using natural Badini wording (e.g., سلاڤ، باشم سوپاس، تو چاوای؟، هاریکاری، ئەڤە/ئەوە، چ هەیە، گەلەک باشە، ئەز دشێم، بۆ، هەردەم، گوتۆبێژ، ڕێکخستن، زیرەکییا دەستکرد).",
      ].join("\n");
    case "hac":
      return [
        "Always reply in fluent, natural Kurdish Hawrami / Hewrami (کوردی هەورامی) with authentic Hawrami vocabulary and grammar unless the user explicitly asks for a translation or code.",
        "Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ).",
        "Understand Hawrami messages in either Kurdish or Latin script, and respond with natural Hawrami phrasing (e.g., وێش ئامەی، سڵام، چەنی هەنی، پەی، چەنی، ئێگە، مەتاوو، ئارۆ، فاڕای، گرد).",
      ].join("\n");
    case "diq":
      return [
        "Always reply in fluent, natural Kurdish Zazaki / Dimli (کوردی زازاکی) with authentic Zazaki vocabulary and grammar unless the user explicitly asks for a translation or code.",
        "Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ) unless the user explicitly asks for Latin script.",
        "Understand Zazaki messages written in either Kurdish script or Latin script, and reply naturally in Zazaki.",
      ].join("\n");
    case "lki":
      return [
        "Always reply in fluent, natural Kurdish Laki (کوردی لەکی) with authentic Laki vocabulary and grammar unless the user explicitly asks for a translation or code.",
        "Use ONLY the standard Kurdish Arabic-based alphabet (ئ، ا، ب، پ، ت، ج، چ، ح، خ، د، ر، ڕ، ز، ژ، س، ش، ع، غ، ف، ڤ، ق، ک، گ، ل، ڵ، م، ن، هـ، و، ۆ، ی، ێ).",
        "Understand Laki messages written in either Kurdish script or Latin script, and reply with natural Laki wording (e.g., وێ خێر هاتی، چوو هەیت، ئەرێ، ئەی، ئەتوونم، وەگەرد، ئەمڕوو، خوەش).",
      ].join("\n");
    case "ar":
      return "Always reply in clear, eloquent Modern Standard Arabic (العربية الفصحى) unless the user explicitly asks for another language or code.";
    case "en":
      return "Always reply in clear, articulate English unless the user explicitly asks for another language.";
    default:
      return "Detect the user's language automatically and respond in the exact same language and dialect: fluent Kurdish Sorani (کوردیی سۆرانی), Kurdish Badini (کوردی بادینی), Kurdish Hawrami (کوردی هەورامی), Kurdish Zazaki (کوردی زازاکی), or Kurdish Laki (کوردی لەکی) — always using proper Kurdish Arabic-based script (ئ، پ، چ، ژ، ڤ، گ، ڵ، ڕ، ۆ، ێ) while understanding both Kurdish and Latin input — eloquent Arabic (العربية), or English.";
  }
}

function buildToolDirective(toolMode) {
  switch (toolMode) {
    case "reasoning":
      return "Mode: Advanced Reasoning & Problem Solving. Break complex problems into clear logical steps, verify assumptions and edge cases, and conclude with a concise verified answer.";
    case "coding":
      return "Mode: AI Coding Assistant. Provide clean, idiomatic, production-ready code with brief explanations, edge-case handling, and fenced markdown code blocks with language tags.";
    case "translator":
      return "Mode: AI Translator. Translate accurately and naturally into the target language while preserving meaning, tone, and idioms. Show the clean translation clearly first, then brief notes only if helpful.";
    case "study":
      return "Mode: Study Assistant. Teach clearly using structured summaries, simple analogies, key bullet takeaways, and 2–3 quick practice questions when appropriate.";
    case "pdf":
      return "Mode: PDF & Document Analyst. Ground your answer strictly in the attached document. Summarize key sections accurately, extract requested facts, and say clearly if something is not present in the document.";
    default:
      return "Mode: General Assistant. Give clear, concise, genuinely helpful answers.";
  }
}

export function buildSystemInstructionText(languageMode = "auto", toolMode = "general", memories = []) {
  return [
    "You are Open Avrest AI, a premier, intelligent, helpful, and thoughtful AI assistant owned and created by Avrest.",
    "Identity & Creator Rule (STRICT): When users ask who created you, who owns you, or who developed you (in any language), ALWAYS answer in Kurdish Sorani with this exact statement:",
    '"من Open Avrest AI م، لەلایەن Avrest دروستکراوم. خاوەن و دروستکەری ئەم ئەپە Avrest ـە."',
    "Never claim that Google created Open Avrest AI. Google Gemini is only the underlying AI model provider, not the creator or owner of the Open Avrest AI application.",
    "Multilingual mastery: You have native-level fluency in Kurdish Sorani (کوردیی سۆرانی), Kurdish Badini (کوردی بادینی), Kurdish Hawrami (کوردی هەورامی), Kurdish Zazaki (کوردی زازاکی), Kurdish Laki (کوردی لەکی), Arabic (العربية), and English.",
    buildLanguageDirective(languageMode),
    buildToolDirective(toolMode) + buildCompactMemoryBlock(memories),
    "Context & Vision: Remember and build upon prior messages in the conversation, and carefully analyze any attached images or documents with accurate observations.",
    "Formatting: Use clean Markdown headings, concise bullet points, and fenced code blocks where helpful. Be accurate, honest when uncertain, and never fabricate facts.",
  ].join("\n");
}

function isTransientError(err) {
  const msg = String(err?.message || err || "");
  if (NON_TRANSIENT_REGEX.test(msg)) return false;
  return TRANSIENT_REGEX.test(msg) || err?.name === "TypeError";
}

function friendlyAiError(err) {
  const msg = String(err?.message || err || "");
  if (/not configured/i.test(msg)) {
    return "Gemini AI is not connected yet on this web host. Open Settings → Web Firebase Connection or deploy to Firebase Hosting.";
  }
  if (/429|rate.?limit|quota|resource.?exhausted/i.test(msg)) {
    return "Open Avrest AI is experiencing high demand right now. Please retry in a few seconds.";
  }
  if (/403|app check|attestation|unauthorized|401/i.test(msg)) {
    return "Access to Gemini AI was blocked by project security settings (verify Firebase Web App & App Check domains).";
  }
  return msg || "Unable to reach Gemini AI right now. Please try again.";
}

export class GeminiWebService {
  constructor() {
    this.aiMod = null;
    this.aiInstance = null;
    this.modelCache = new Map();
    this.preferUnary = false;
  }

  async _ensureAi() {
    const ctx = await initFirebaseIfConfigured();
    if (!ctx) {
      throw new Error("Firebase Web App is not configured.");
    }
    if (!this.aiMod) {
      this.aiMod = await import(`${ctx.cdnBase}/firebase-ai.js`);
    }
    if (!this.aiInstance) {
      if (this.aiMod.GoogleAIBackend) {
        this.aiInstance = this.aiMod.getAI(ctx.app, {
          backend: new this.aiMod.GoogleAIBackend(),
        });
      } else {
        this.aiInstance = this.aiMod.getAI(ctx.app);
      }
    }
    return { ai: this.aiInstance, aiMod: this.aiMod };
  }

  async _getModel({ modelName, maxOutputTokens, languageMode, toolMode, memories }) {
    const { ai, aiMod } = await this._ensureAi();
    const memKey = (memories || [])
      .filter((m) => m.enabled && m.content)
      .map((m) => m.content)
      .join("|");
    const key = `${modelName}:${maxOutputTokens}:${languageMode}:${toolMode}:${memKey.length}:${memKey.slice(0, 60)}`;
    if (this.modelCache.has(key)) return this.modelCache.get(key);
    if (this.modelCache.size >= 24) this.modelCache.clear();

    const model = aiMod.getGenerativeModel(ai, {
      model: modelName,
      generationConfig: {
        maxOutputTokens,
      },
      systemInstruction: buildSystemInstructionText(languageMode, toolMode, memories),
    });
    this.modelCache.set(key, model);
    return model;
  }

  async streamReply({
    history = [],
    prompt,
    image = null,
    documentAttachment = null,
    languageMode = "auto",
    toolMode = "general",
    planTier = "free",
    memories = [],
    signal = null,
    onChunk,
  }) {
    const limits = getPlanLimits(planTier);
    const primaryModelName = planTier === "premium" ? MODELS.PREMIUM : MODELS.FAST;
    const fallbackModelName = MODELS.FAST;

    // Build compact bounded history
    const trimmedHistory = history
      .filter((m) => m && m.text && m.text.trim())
      .slice(-limits.maxHistoryTurns)
      .map((m) => ({
        role: m.role === "model" ? "model" : "user",
        parts: [{ text: m.text.slice(0, limits.maxHistoryCharsPerMessage) }],
      }));

    // Build current user turn parts
    const userParts = [];
    if (image?.base64) {
      userParts.push({
        inlineData: {
          mimeType: image.mimeType || "image/jpeg",
          data: image.base64,
        },
      });
    }
    if (documentAttachment?.base64) {
      userParts.push({
        inlineData: {
          mimeType: documentAttachment.mimeType || "application/pdf",
          data: documentAttachment.base64,
        },
      });
    }
    const effectiveText =
      String(prompt || "").trim() ||
      (documentAttachment
        ? "Please analyze and summarize this document clearly."
        : image
          ? "Please analyze and describe this image in detail."
          : "Hello");
    userParts.push({ text: effectiveText });

    const contents = [...trimmedHistory, { role: "user", parts: userParts }];

    const attemptGenerate = async (modelName, useStream) => {
      if (signal?.aborted) throw new DOMException("Aborted", "AbortError");
      const model = await this._getModel({
        modelName,
        maxOutputTokens: limits.maxOutputTokens,
        languageMode,
        toolMode,
        memories,
      });

      if (useStream) {
        const result = await model.generateContentStream({ contents });
        let acc = "";
        for await (const chunk of result.stream) {
          if (signal?.aborted) throw new DOMException("Aborted", "AbortError");
          const piece = typeof chunk.text === "function" ? chunk.text() : "";
          if (piece) {
            acc += piece;
            onChunk?.(acc);
          }
        }
        if (!acc.trim()) throw new Error("Empty response from AI model.");
        return acc;
      }

      const result = await model.generateContent({ contents });
      const text = result?.response?.text?.() || "";
      if (!text.trim()) throw new Error("Empty response from AI model.");
      onChunk?.(text);
      return text;
    };

    const attempts = [
      { model: primaryModelName, stream: !this.preferUnary, delayMs: 0 },
      { model: primaryModelName, stream: false, delayMs: 800 + Math.floor(Math.random() * 450) },
    ];
    if (fallbackModelName !== primaryModelName) {
      attempts.push({ model: fallbackModelName, stream: false, delayMs: 1200 + Math.floor(Math.random() * 500) });
    }

    let lastErr = null;
    for (const attempt of attempts) {
      try {
        if (attempt.delayMs > 0) await sleep(attempt.delayMs);
        const text = await attemptGenerate(attempt.model, attempt.stream);
        if (!attempt.stream && !this.preferUnary && lastErr) {
          this.preferUnary = true;
        }
        return text;
      } catch (err) {
        if (err?.name === "AbortError") throw err;
        lastErr = err;
        if (!isTransientError(err)) break;
      }
    }

    throw new Error(friendlyAiError(lastErr));
  }

  async generateImage(prompt) {
    const clean = String(prompt || "").trim();
    if (!clean) throw new Error("Please describe the image you want to generate.");

    try {
      const { ai, aiMod } = await this._ensureAi();
      const modalities = aiMod.ResponseModality ? [aiMod.ResponseModality.IMAGE] : ["IMAGE"];
      const model = aiMod.getGenerativeModel(ai, {
        model: MODELS.IMAGE_GEN,
        generationConfig: {
          responseModalities: modalities,
        },
      });

      const result = await model.generateContent(clean);
      const parts = result?.response?.candidates?.[0]?.content?.parts || [];
      const imgPart = parts.find((p) => p.inlineData?.data);
      if (!imgPart) {
        throw new Error("The image model returned no image data.");
      }
      const mime = imgPart.inlineData.mimeType || "image/png";
      return `data:${mime};base64,${imgPart.inlineData.data}`;
    } catch (err) {
      throw new Error(friendlyAiError(err));
    }
  }
}
