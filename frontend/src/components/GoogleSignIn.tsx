import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { api } from "../services/api";
import { useAuth } from "../stores/auth";
import { googleChannel, googleResultKey, googleStartUrl, prepareGoogleAttempt,
  resolveGoogleResult, storedGoogleAttempt, validGoogleResult, type GoogleAttempt } from "../services/googleAuth";

export default function GoogleSignIn({ onError }: { onError: (error: string) => void }) {
  const [attempt, setAttempt] = useState<GoogleAttempt | null>(null);
  const [status, setStatus] = useState("Loading Google sign-in…");
  const [busy, setBusy] = useState(false);
  const [available, setAvailable] = useState(false);
  const popup = useRef<Window | null>(null);
  const processing = useRef(false);
  const announcedClosed = useRef<Window | null>(null);
  const navigate = useNavigate();
  const setAuth = useAuth(state => state.set);

  useEffect(() => {
    let active = true;
    async function setup() {
      try {
        // All network and Web Crypto preparation finishes BEFORE the button is enabled.
        const [{ data }, prepared] = await Promise.all([
          api.get<{ clientId: string; redirectEnabled: boolean }>("/api/auth/google/config"), prepareGoogleAttempt(),
        ]);
        if (!active) return;
        setAttempt(prepared);
        setAvailable(Boolean(data.clientId && data.redirectEnabled));
        setStatus(data.clientId && data.redirectEnabled ? "" : "Google sign-in is temporarily unavailable. Please use email.");
      } catch { if (active) setStatus("Could not load Google sign-in. Please refresh or use email."); }
    }
    void setup();
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (!attempt) return;
    let active = true;
    const channel = typeof BroadcastChannel !== "undefined" ? new BroadcastChannel(googleChannel(attempt.flow)) : null;
    async function receive(value: unknown) {
      if (!active || processing.current || !validGoogleResult(value) || value.flow !== attempt!.flow) return;
      processing.current = true;
      setBusy(true);
      setStatus("Signing in…");
      try {
        const session = await resolveGoogleResult(value);
        if (!active) return;
        setAuth(session.token, session.user);
        channel?.postMessage({ complete: true });
        popup.current?.close();
        navigate("/matches/demo", { replace: true });
      } catch (error) {
        if (active) { setStatus(""); onError(error instanceof Error ? error.message : "Google sign-in failed. Please try again."); }
        channel?.postMessage({ complete: true });
        popup.current?.close();
      } finally { if (active) setBusy(false); }
    }
    if (channel) channel.onmessage = event => { void receive(event.data); };
    const message = (event: MessageEvent) => {
      if (event.origin === window.location.origin && event.source === popup.current) void receive(event.data);
    };
    const storage = (event: StorageEvent) => {
      if (event.key === googleResultKey(attempt.flow) && event.newValue) {
        try { void receive(JSON.parse(event.newValue)); } catch { /* Ignore unrelated malformed messages. */ }
      }
    };
    window.addEventListener("message", message);
    window.addEventListener("storage", storage);
    return () => {
      active = false; channel?.close();
      window.removeEventListener("message", message);
      window.removeEventListener("storage", storage);
    };
  }, [attempt, navigate, onError, setAuth]);

  useEffect(() => {
    const timer = window.setInterval(() => {
      const current = popup.current;
      if (current && !processing.current && current.closed && announcedClosed.current !== current) {
        announcedClosed.current = current;
        setBusy(false);
        setStatus("The Google window closed or disconnected. Try again or continue in this tab.");
      }
    }, 500);
    return () => window.clearInterval(timer);
  }, []);

  function start(forceRedirect = false) {
    if (!attempt || !available) return;
    if (!storedGoogleAttempt(attempt.flow)) {
      onError("Google sign-in expired. Refresh this page and try again."); return;
    }
    processing.current = false;
    announcedClosed.current = null;
    onError("");
    setBusy(true);
    const mobile = window.matchMedia?.("(pointer: coarse)").matches;
    if (forceRedirect || mobile) {
      window.location.assign(googleStartUrl(attempt, "redirect"));
      return;
    }
    // No await, fetch, script loading, or timer before opening: preserve user activation.
    try { popup.current = window.open(googleStartUrl(attempt, "popup"), "krikbuzz-google", "popup,width=500,height=650"); }
    catch { popup.current = null; }
    if (!popup.current) {
      // Blocked popups automatically use a first-party, same-tab redirect.
      window.location.assign(googleStartUrl(attempt, "redirect"));
      return;
    }
    setStatus("Complete sign-in in the Google window, or continue in this tab below.");
    setBusy(false);
  }

  return <>
    <div className="google-signin">
      <button type="button" className="google-signin-button" disabled={!available || !attempt || busy} onClick={() => start()}>
        <svg width="18" height="18" viewBox="0 0 24 24" aria-hidden="true"><path fill="#4285F4" d="M21.6 12.2c0-.7-.1-1.4-.2-2H12v3.9h5.4a4.6 4.6 0 0 1-2 3v2.5h3.3c1.9-1.8 2.9-4.3 2.9-7.4Z"/><path fill="#34A853" d="M12 22c2.7 0 5-.9 6.7-2.4l-3.3-2.5c-.9.6-2 1-3.4 1-2.6 0-4.8-1.8-5.6-4.1H3v2.6A10 10 0 0 0 12 22Z"/><path fill="#FBBC05" d="M6.4 14a6 6 0 0 1 0-4V7.4H3a10 10 0 0 0 0 9.2L6.4 14Z"/><path fill="#EA4335" d="M12 5.9c1.5 0 2.8.5 3.8 1.5l2.9-2.9A9.6 9.6 0 0 0 12 2a10 10 0 0 0-9 5.4L6.4 10C7.2 7.7 9.4 5.9 12 5.9Z"/></svg>
        {busy ? "Signing in…" : "Continue with Google"}
      </button>
    </div>
    {available && attempt && <button type="button" className="google-redirect" disabled={busy} onClick={() => start(true)}>Continue with Google in this tab</button>}
    <p className="subtle" role="status">{status}</p>
  </>;
}
