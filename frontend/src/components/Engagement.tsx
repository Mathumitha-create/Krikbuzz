import { useState, useId } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  Target,
  Trophy,
  Send,
  Sparkles,
  Mic,
  Volume2,
  Lock,
  MessageCircle,
} from "lucide-react";
import { api, message } from "../services/api";
import { useAuth } from "../stores/auth";
import type { Match, Rank, Chat } from "../types";
export function Gate() {
  return (
    <div className="empty">
      <Lock size={23} />
      <p>Join in with your fan account.</p>
      <Link to="/login" className="btn small">
        Sign in
      </Link>
    </div>
  );
}
export function Leaderboard() {
  const { data = [], isError } = useQuery<Rank[]>({
    queryKey: ["leaderboard", "demo"],
    queryFn: async () => (await api.get("/api/matches/demo/leaderboard")).data,
  });
  return (
    <section className="panel">
      <h3>
        <Trophy size={18} className="green" /> Fan leaderboard
      </h3>
      {isError ? (
        <p className="error">Leaderboard unavailable.</p>
      ) : data.length ? (
        data.slice(0, 10).map((p, n) => (
          <div className="rank" key={p.id}>
            <span className="rank-num">{String(n + 1).padStart(2, "0")}</span>
            <span className="avatar">{p.name[0]}</span>
            <b>{p.name}</b>
            <strong>
              {p.points}
              <small> pts</small>
            </strong>
          </div>
        ))
      ) : (
        <div className="empty">
          <Trophy size={26} />
          <p>The first spot is waiting.</p>
          <small>Rankings appear after predictions settle.</small>
        </div>
      )}
    </section>
  );
}
export function Predict({
  match,
  offline,
}: {
  match: Match;
  offline: boolean;
}) {
  const user = useAuth((s) => s.user);
  const [bucket, setBucket] = useState("6-10"),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const query = useQueryClient();
  const i = match.state.innings[match.state.current - 1],
    over = Math.floor(i.legal / 6) + 1 + (i.started ? 1 : 0);
  const { data: history = [] } = useQuery<
    {
      id: string;
      over_number: number;
      innings_number: number;
      bucket: string;
      status: string;
      points: number;
      match_cycle_id: string;
    }[]
  >({
    queryKey: ["predictions", user?.id],
    queryFn: async () =>
      (await api.get("/api/matches/demo/predictions/me")).data,
    enabled: !!user,
  });
  const submitted = history.find(
    (p) =>
      p.over_number === over &&
      p.innings_number === i.number &&
      p.match_cycle_id === match.state.cycleId,
  );
  async function submit() {
    setBusy(true);
    setError("");
    try {
      await api.post("/api/matches/demo/predictions", {
        innings: i.number,
        over,
        bucket,
      });
      await query.invalidateQueries({ queryKey: ["predictions"] });
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="panel predict">
      <div className="row">
        <h3>
          <Target size={18} className="green" /> Call the next over
        </h3>
        <span className="tag">+10 PTS</span>
      </div>
      <p className="subtle">How many runs in over {Math.min(over, 20)}?</p>
      {!user ? (
        <Gate />
      ) : (
        <>
          <div className="buckets">
            {["0-5", "6-10", "11+"].map((b) => (
              <button
                key={b}
                className={bucket === b ? "selected" : ""}
                onClick={() => setBucket(b)}
                disabled={!!submitted || offline || i.complete || over > 20}
              >
                <strong>{b}</strong>
                <small>runs</small>
              </button>
            ))}
          </div>
          <button
            className="btn full"
            disabled={busy || !!submitted || offline || i.complete || over > 20}
            onClick={submit}
          >
            {submitted
              ? "Prediction submitted"
              : i.complete || over > 20
                ? "Innings predictions closed"
                : "Lock in prediction"}
            <Target size={16} />
          </button>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <div className="row prediction-info">
            <span>Locks on the first delivery</span>
            <b>{history.reduce((s, p) => s + p.points, 0)} total pts</b>
          </div>
          {history.slice(0, 3).map((p) => (
            <div className="prediction-history" key={p.id}>
              Over {p.over_number} · {p.bucket} runs{" "}
              <span>
                {p.status === "SETTLED" ? `+${p.points} pts` : "Pending"}
              </span>
            </div>
          ))}
        </>
      )}
    </section>
  );
}
export function ChatPanel({ offline }: { offline: boolean }) {
  const user = useAuth((s) => s.user),
    [text, setText] = useState(""),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const query = useQueryClient();
  const { data = [], isError } = useQuery<Chat[]>({
    queryKey: ["chat", "demo"],
    queryFn: async () => (await api.get("/api/matches/demo/chat")).data,
  });
  async function send(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await api.post("/api/matches/demo/chat", { text });
      setText("");
      query.invalidateQueries({ queryKey: ["chat", "demo"] });
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="panel">
      <h3>
        <MessageCircle size={18} className="green" /> The fan stand
      </h3>
      <p className="subtle">A shared match. A shared conversation.</p>
      <div className="chat-feed">
        {isError ? (
          <p className="error">Chat unavailable.</p>
        ) : data.length ? (
          [...data].reverse().map((c) => (
            <article className="chat-message" key={c.id}>
              <div className="row">
                <b>{c.name}</b>
                <small>
                  {new Date(c.created_at).toLocaleTimeString([], {
                    hour: "2-digit",
                    minute: "2-digit",
                  })}
                </small>
              </div>
              <p>{c.text}</p>
            </article>
          ))
        ) : (
          <div className="empty">
            <MessageCircle size={26} />
            <p>Be the first voice in the stand.</p>
          </div>
        )}
      </div>
      {user ? (
        <form className="chat-input" onSubmit={send}>
          <input
            aria-label="Chat message"
            placeholder="Talk cricket…"
            maxLength={500}
            value={text}
            onChange={(e) => setText(e.target.value)}
            disabled={offline}
          />
          <button
            className="btn small"
            aria-label="Send message"
            disabled={offline || busy || !text.trim()}
          >
            <Send size={17} />
          </button>
        </form>
      ) : (
        <Gate />
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <small className="subtle">
        AI moderated · Keep it about the game · 500 characters
      </small>
    </section>
  );
}
export function Ask({ offline }: { offline: boolean }) {
  const questionId = useId();
  const { data: availability } = useQuery<{ aiAvailable: boolean }>({
    queryKey: ["ai-availability"],
    queryFn: async () => (await api.get("/api/matches/demo")).data,
  });
  const user = useAuth((s) => s.user),
    [question, setQuestion] = useState(""),
    [answer, setAnswer] = useState(""),
    [seq, setSeq] = useState(0),
    [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [lang, setLang] = useState("en-IN");
  const speechSupported =
    "SpeechRecognition" in window || "webkitSpeechRecognition" in window;
  async function send(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      const r = await api.post("/api/matches/demo/ask", { question });
      setAnswer(r.data.answer);
      setSeq(r.data.seq);
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  function voice() {
    type Rec = {
      lang: string;
      start: () => void;
      onresult: (e: { results: { transcript: string }[][] }) => void;
      onerror: () => void;
    };
    const w = window as unknown as {
      SpeechRecognition?: new () => Rec;
      webkitSpeechRecognition?: new () => Rec;
    };
    const Constructor = w.SpeechRecognition || w.webkitSpeechRecognition;
    if (!Constructor) return;
    const r = new Constructor();
    r.lang = lang;
    r.onresult = (e) => setQuestion(e.results[0][0].transcript);
    r.onerror = () =>
      setError("Speech recognition failed. Please type your question.");
    r.start();
  }
  return (
    <section className="panel ask">
      <h3>
        <Sparkles size={18} className="green" /> Ask the Match
      </h3>
      <p className="subtle">Real match facts. Straight answers.</p>
      {!user ? (
        <Gate />
      ) : (
        <>
          <div className="suggestions">
            {[
              "Who is the top scorer?",
              "What is the current run rate?",
              "Who is currently batting?",
            ].map((q) => (
              <button onClick={() => setQuestion(q)} key={q}>
                {q}
                <span>↗</span>
              </button>
            ))}
          </div>
          <form onSubmit={send}>
            <label className="sr-only" htmlFor={questionId}>
              Your match question
            </label>
            <textarea
              id={questionId}
              placeholder="What would you like to know?"
              maxLength={300}
              value={question}
              onChange={(e) => setQuestion(e.target.value)}
              disabled={offline}
            />
            <div className="row">
              <div className="voice-tools">
                <select
                  aria-label="Voice language"
                  value={lang}
                  onChange={(e) => setLang(e.target.value)}
                >
                  <option value="en-IN">English</option>
                  <option value="hi-IN">Hindi</option>
                  <option value="ta-IN">Tamil</option>
                </select>
                {speechSupported && (
                  <button
                    className="icon-btn"
                    aria-label="Speak a question"
                    type="button"
                    onClick={voice}
                    disabled={offline}
                  >
                    <Mic size={17} />
                  </button>
                )}
              </div>
              <button
                className="btn small"
                disabled={busy || offline || !question.trim()}
              >
                {busy ? "Checking…" : "Ask"}
                <Send size={14} />
              </button>
            </div>
          </form>
          {!speechSupported && (
            <small className="subtle">
              Voice input is unavailable in this browser.
            </small>
          )}
          {answer && (
            <div className="answer">
              <p>{answer}</p>
              <div className="row">
                <small>Verified snapshot · #{seq}</small>
                {"speechSynthesis" in window && (
                  <button
                    className="icon-btn"
                    aria-label="Read answer aloud"
                    onClick={() => {
                      speechSynthesis.cancel();
                      const u = new SpeechSynthesisUtterance(answer);
                      u.lang = lang;
                      speechSynthesis.speak(u);
                    }}
                  >
                    <Volume2 size={16} />
                  </button>
                )}
              </div>
            </div>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
        </>
      )}
      {availability && !availability.aiAvailable && (
        <p className="subtle ai-unavailable">
          AI generation unavailable. Verified statistical answers are available.
        </p>
      )}
      <div className="ai-note">
        <ShieldIcon /> Grounded in stored match statistics
      </div>
    </section>
  );
}
function ShieldIcon() {
  return <span aria-hidden="true">✓</span>;
}
