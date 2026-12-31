/**
 * Safe, XSS-proof Markdown renderer that escapes ALL untrusted HTML entities
 * before applying strictly allow-listed formatting tags.
 */

export function escapeHtml(str) {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function formatInline(rawText) {
  // Extract inline code segments first so markdown doesn't touch code contents
  const codeTokens = [];
  let text = escapeHtml(rawText).replace(/`([^`\n]+)`/g, (_, code) => {
    const idx = codeTokens.length;
    codeTokens.push(`<code class="md-inline-code">${code}</code>`);
    return `\u0000CODE${idx}\u0000`;
  });

  // Safe links (strictly http/https only)
  text = text.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, (_, label, url) => {
    return `<a href="${url}" target="_blank" rel="noopener noreferrer">${label}</a>`;
  });

  // Bold & italic
  text = text.replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>");
  text = text.replace(/(?<!\*)\*([^*\n]+)\*(?!\*)/g, "<em>$1</em>");

  // Restore inline code
  return text.replace(/\u0000CODE(\d+)\u0000/g, (_, i) => codeTokens[Number(i)]);
}

export function renderMarkdownToElement(markdown, container) {
  container.innerHTML = "";
  const input = String(markdown ?? "");
  const parts = input.split(/```([a-zA-Z0-9_+-]*)\n?([\s\S]*?)```/g);

  // parts: [text, lang, code, text, lang, code, ...]
  for (let i = 0; i < parts.length; i += 3) {
    const prose = parts[i];
    if (prose) {
      const blocks = prose.split(/\n{2,}/);
      for (const block of blocks) {
        const lines = block.split("\n").filter((l) => l.trim().length > 0);
        if (!lines.length) continue;

        let listEl = null;
        let listTag = null;
        const flushList = () => {
          if (listEl) {
            container.appendChild(listEl);
            listEl = null;
            listTag = null;
          }
        };

        for (const rawLine of lines) {
          const line = rawLine.trimEnd();
          const headingMatch = line.match(/^(#{1,3})\s+(.*)$/);
          const ulMatch = line.match(/^\s*[-*•]\s+(.*)$/);
          const olMatch = line.match(/^\s*\d+\.\s+(.*)$/);

          if (headingMatch) {
            flushList();
            const level = Math.min(headingMatch[1].length + 1, 4);
            const h = document.createElement(`h${level}`);
            h.innerHTML = formatInline(headingMatch[2]);
            container.appendChild(h);
          } else if (ulMatch) {
            if (listTag !== "ul") {
              flushList();
              listEl = document.createElement("ul");
              listTag = "ul";
            }
            const li = document.createElement("li");
            li.innerHTML = formatInline(ulMatch[1]);
            listEl.appendChild(li);
          } else if (olMatch) {
            if (listTag !== "ol") {
              flushList();
              listEl = document.createElement("ol");
              listTag = "ol";
            }
            const li = document.createElement("li");
            li.innerHTML = formatInline(olMatch[1]);
            listEl.appendChild(li);
          } else {
            flushList();
            const p = document.createElement("p");
            p.innerHTML = formatInline(line);
            container.appendChild(p);
          }
        }
        flushList();
      }
    }

    if (i + 2 < parts.length) {
      const lang = (parts[i + 1] || "code").trim();
      const code = parts[i + 2] || "";

      const wrap = document.createElement("div");
      wrap.className = "md-code-block";

      const header = document.createElement("div");
      header.className = "md-code-header";

      const langLabel = document.createElement("span");
      langLabel.textContent = lang || "code";

      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "md-code-copy";
      copyBtn.textContent = "Copy";
      copyBtn.addEventListener("click", async () => {
        try {
          await navigator.clipboard.writeText(code);
          copyBtn.textContent = "Copied";
          setTimeout(() => { copyBtn.textContent = "Copy"; }, 1400);
        } catch {
          // Clipboard denied
        }
      });

      header.appendChild(langLabel);
      header.appendChild(copyBtn);

      const pre = document.createElement("pre");
      const codeEl = document.createElement("code");
      codeEl.textContent = code;
      pre.appendChild(codeEl);

      wrap.appendChild(header);
      wrap.appendChild(pre);
      container.appendChild(wrap);
    }
  }
}
