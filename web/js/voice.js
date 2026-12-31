/**
 * Open Avrest AI — Web Voice AI (Speech-to-Text & Text-to-Speech).
 * Uses standard browser Web Speech APIs with safe feature detection and RTL/locale handling.
 */

const SpeechRecognitionCtor =
  typeof window !== "undefined"
    ? window.SpeechRecognition || window.webkitSpeechRecognition || null
    : null;

function cleanForSpeech(text) {
  return String(text || "")
    .replace(/```[\s\S]*?```/g, " code block ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    .replace(/[#*_~>]+/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

export class VoiceService {
  constructor() {
    this.recognition = null;
    this.isListening = false;
    this.isSpeaking = false;
    this.speakingId = null;
    this.onSpeakingChange = null;
  }

  get isSttSupported() {
    return Boolean(SpeechRecognitionCtor);
  }

  get isTtsSupported() {
    return typeof window !== "undefined" && "speechSynthesis" in window;
  }

  startListening({ localeTag = "en-US", onPartial, onFinal, onError, onEnd }) {
    if (!SpeechRecognitionCtor) {
      onError?.("unsupported");
      return false;
    }

    this.stopListening();
    this.stopSpeaking();

    try {
      const rec = new SpeechRecognitionCtor();
      rec.lang = localeTag || "en-US";
      rec.interimResults = true;
      rec.continuous = false;
      rec.maxAlternatives = 1;

      let latestTranscript = "";

      rec.onresult = (event) => {
        let interim = "";
        let finalized = "";
        for (let i = event.resultIndex; i < event.results.length; i += 1) {
          const piece = event.results[i][0]?.transcript || "";
          if (event.results[i].isFinal) {
            finalized += piece;
          } else {
            interim += piece;
          }
        }
        const combined = (finalized || interim).trim();
        if (combined) {
          latestTranscript = combined;
          onPartial?.(combined);
        }
        if (finalized.trim()) {
          onFinal?.(finalized.trim());
          latestTranscript = "";
        }
      };

      rec.onerror = (event) => {
        this.isListening = false;
        this.recognition = null;
        if (event?.error !== "aborted" && event?.error !== "no-speech") {
          onError?.(event.error || "speech_error");
        }
        onEnd?.();
      };

      rec.onend = () => {
        const leftover = latestTranscript.trim();
        this.isListening = false;
        this.recognition = null;
        if (leftover) {
          onFinal?.(leftover);
        }
        onEnd?.();
      };

      this.recognition = rec;
      this.isListening = true;
      rec.start();
      return true;
    } catch (err) {
      this.isListening = false;
      this.recognition = null;
      onError?.(err?.message || "speech_error");
      onEnd?.();
      return false;
    }
  }

  stopListening() {
    if (this.recognition) {
      try {
        this.recognition.stop();
      } catch {
        // Ignore already-stopped recognition
      }
      this.recognition = null;
    }
    this.isListening = false;
  }

  pickVoice(localeTag) {
    if (!this.isTtsSupported) return null;
    const voices = window.speechSynthesis.getVoices() || [];
    if (!voices.length) return null;
    const target = String(localeTag || "en-US").toLowerCase();
    const base = target.split("-")[0];

    let match = voices.find((v) => v.lang.toLowerCase() === target);
    if (match) return match;
    match = voices.find((v) => v.lang.toLowerCase().startsWith(base));
    if (match) return match;

    // Fallback Arabic-script voice when browser lacks dedicated Kurdish TTS voice
    if (["ckb", "kmr", "hac", "diq", "lki"].includes(base)) {
      match = voices.find((v) => v.lang.toLowerCase().startsWith("ar"));
      if (match) return match;
    }
    return null;
  }

  speak({ id, text, localeTag = "en-US" }) {
    if (!this.isTtsSupported) return false;
    const clean = cleanForSpeech(text);
    if (!clean) return false;

    this.stopSpeaking();

    try {
      const utterance = new SpeechSynthesisUtterance(clean);
      utterance.lang = localeTag || "en-US";
      const matchedVoice = this.pickVoice(localeTag);
      if (matchedVoice) {
        utterance.voice = matchedVoice;
        utterance.lang = matchedVoice.lang;
      }
      utterance.rate = 0.98;
      utterance.pitch = 1.0;

      utterance.onstart = () => {
        this.isSpeaking = true;
        this.speakingId = id;
        this.onSpeakingChange?.(true, id);
      };
      utterance.onend = () => {
        if (this.speakingId === id) {
          this.isSpeaking = false;
          this.speakingId = null;
          this.onSpeakingChange?.(false, null);
        }
      };
      utterance.onerror = () => {
        if (this.speakingId === id) {
          this.isSpeaking = false;
          this.speakingId = null;
          this.onSpeakingChange?.(false, null);
        }
      };

      this.isSpeaking = true;
      this.speakingId = id;
      this.onSpeakingChange?.(true, id);
      window.speechSynthesis.speak(utterance);
      return true;
    } catch {
      this.isSpeaking = false;
      this.speakingId = null;
      this.onSpeakingChange?.(false, null);
      return false;
    }
  }

  stopSpeaking() {
    if (this.isTtsSupported) {
      try {
        window.speechSynthesis.cancel();
      } catch {
        // Ignore cancel errors
      }
    }
    if (this.isSpeaking || this.speakingId !== null) {
      this.isSpeaking = false;
      this.speakingId = null;
      this.onSpeakingChange?.(false, null);
    }
  }
}
