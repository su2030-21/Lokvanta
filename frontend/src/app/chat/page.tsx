"use client";

import { useState } from "react";
import { Send } from "lucide-react";
import { sendChatMessage, ApiClientError, type ChatReply } from "@/lib/api";

type Lang = "auto" | "en" | "kn";
type Turn = { from: "user"; text: string } | { from: "bot"; reply: ChatReply };

const TEXT = {
  en: { title: "Ask Lokvanta", hint: "Ask how to file or track a complaint. Answers come only from saved knowledge items and are cited.", send: "Send", placeholder: "Type your question", unreviewed: "Not yet reviewed", sources: "Sources", error: "Could not get an answer. Please try again." },
  kn: { title: "ಲೋಕವಂತನನ್ನು ಕೇಳಿ", hint: "ದೂರು ಸಲ್ಲಿಸುವ ಅಥವಾ ಟ್ರ್ಯಾಕ್ ಮಾಡುವ ಬಗ್ಗೆ ಕೇಳಿ. ಉತ್ತರಗಳು ಉಳಿಸಿದ ಮಾಹಿತಿಯಿಂದ ಮಾತ್ರ ಬರುತ್ತವೆ.", send: "ಕಳುಹಿಸಿ", placeholder: "ನಿಮ್ಮ ಪ್ರಶ್ನೆ ಟೈಪ್ ಮಾಡಿ", unreviewed: "ಇನ್ನೂ ಪರಿಶೀಲಿಸಲಾಗಿಲ್ಲ", sources: "ಮೂಲಗಳು", error: "ಉತ್ತರ ಸಿಗಲಿಲ್ಲ. ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ." },
} as const;

export default function ChatPage() {
  const [lang, setLang] = useState<Lang>("auto");
  const [input, setInput] = useState("");
  const [turns, setTurns] = useState<Turn[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(false);
  const t = TEXT[lang === "kn" ? "kn" : "en"];

  async function send() {
    const message = input.trim();
    if (message.length < 2 || busy) return;
    setInput("");
    setError(false);
    setBusy(true);
    setTurns((p) => [...p, { from: "user", text: message }]);
    try {
      const reply = await sendChatMessage(message, lang);
      setTurns((p) => [...p, { from: "bot", reply }]);
    } catch (e) {
      if (!(e instanceof ApiClientError)) console.error(e);
      setError(true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="max-w-2xl mx-auto px-4 py-8">
      <h1 className="text-2xl font-bold text-[#0F4C4C]">{t.title}</h1>
      <p className="text-sm text-[#4B5563] mt-1">{t.hint}</p>

      <div role="group" aria-label="Language" className="flex gap-2 mt-4">
        {(["auto", "en", "kn"] as const).map((l) => (
          <button
            key={l}
            type="button"
            aria-pressed={lang === l}
            onClick={() => setLang(l)}
            className={`px-3 py-2 text-sm rounded border min-h-[44px] ${lang === l ? "bg-[#0F4C4C] text-white" : "bg-white text-[#111827] border-[#E5E7EB]"}`}
          >
            {l === "auto" ? "Auto" : l === "en" ? "English" : "ಕನ್ನಡ"}
          </button>
        ))}
      </div>

      <ul className="mt-6 space-y-3" aria-live="polite">
        {turns.map((turn, i) =>
          turn.from === "user" ? (
            <li key={i} className="ml-auto max-w-[85%] bg-[#FAF9F6] border border-[#E5E7EB] rounded p-3 text-sm whitespace-pre-wrap">{turn.text}</li>
          ) : (
            <li key={i} className="max-w-[85%] bg-white border border-[#E5E7EB] rounded p-3 text-sm">
              <p className="whitespace-pre-wrap">{turn.reply.reply}</p>
              {turn.reply.sources.length > 0 && (
                <div className="mt-2 text-xs text-[#4B5563]">
                  <span className="font-semibold">{t.sources}: </span>
                  {turn.reply.sources.map((s) => (
                    <span key={s.id} className="mr-2">
                      {s.url ? <a href={s.url} className="underline" rel="noopener noreferrer">{s.title}</a> : s.title}
                      {s.reviewStatus !== "APPROVED" && <em className="ml-1 text-[#B5502B]">({t.unreviewed})</em>}
                    </span>
                  ))}
                </div>
              )}
            </li>
          )
        )}
      </ul>
      {error && <p role="alert" className="mt-3 text-sm text-[#B42318]">{t.error}</p>}

      <form
        className="mt-4 flex gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void send();
        }}
      >
        <input
          value={input}
          onChange={(e) => setInput(e.target.value)}
          maxLength={500}
          placeholder={t.placeholder}
          aria-label={t.placeholder}
          className="flex-1 border border-[#E5E7EB] rounded px-3 min-h-[44px] text-sm"
        />
        <button type="submit" disabled={busy} className="px-4 min-h-[44px] rounded bg-[#B5502B] text-white text-sm font-semibold flex items-center gap-2 disabled:opacity-60">
          <Send className="w-4 h-4" />
          {t.send}
        </button>
      </form>
    </main>
  );
}
