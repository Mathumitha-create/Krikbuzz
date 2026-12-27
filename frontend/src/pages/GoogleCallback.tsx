import { useEffect, useMemo, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { googleChannel, googleError, googleResultKey, resolveGoogleResult,
  storedGoogleAttempt, validGoogleResult, type GoogleResult } from "../services/googleAuth";
import { useAuth } from "../stores/auth";

export default function GoogleCallback() {
  const location = useLocation();
  const navigate = useNavigate();
  const setAuth = useAuth(state => state.set);
  const result = useMemo(() => Object.fromEntries(new URLSearchParams(location.hash.slice(1))) as unknown as GoogleResult, [location.hash]);
  const [status, setStatus] = useState("Completing Google sign-in…");
  const [failed, setFailed] = useState(false);
  const [canFinishHere, setCanFinishHere] = useState(false);

  async function finishHere() {
    setStatus("Signing in…"); setFailed(false);
    try {
      const session = await resolveGoogleResult(result);
      setAuth(session.token, session.user);
      navigate("/matches/demo", { replace: true });
    } catch (error) { setFailed(true); setStatus(error instanceof Error ? error.message : googleError()); }
  }

  useEffect(() => {
    // Only a short-lived, verifier-bound ticket reaches this fragment; clear it immediately.
    window.history.replaceState(window.history.state, "", window.location.pathname + window.location.search);
    if (!validGoogleResult(result)) {
      setFailed(true); setStatus(googleError("invalid_state")); return;
    }
    if (result.mode !== "popup") {
      let active = true;
      resolveGoogleResult(result).then(session => {
        if (!active) return;
        setAuth(session.token, session.user); navigate("/matches/demo", { replace: true });
      }).catch(error => { if (active) { setFailed(true); setStatus(error instanceof Error ? error.message : googleError()); } });
      return () => { active = false; };
    }
    // BroadcastChannel survives a severed window.opener; storage is a compatibility fallback.
    const channel = typeof BroadcastChannel !== "undefined" ? new BroadcastChannel(googleChannel(result.flow)) : null;
    if (channel) channel.onmessage = event => { if (event.data?.complete) window.close(); };
    function publish() {
      channel?.postMessage(result);
      try { window.opener?.postMessage(result, window.location.origin); } catch { /* COOP may sever the opener. */ }
      try {
        localStorage.setItem(googleResultKey(result.flow), JSON.stringify(result));
        localStorage.removeItem(googleResultKey(result.flow));
      } catch { /* Other transports still work with storage disabled. */ }
    }
    publish();
    const interval = window.setInterval(publish, 500);
    const timeout = window.setTimeout(() => {
      window.clearInterval(interval);
      setCanFinishHere(Boolean(storedGoogleAttempt(result.flow)));
      setStatus(result.error ? googleError(result.error) : "Return to your original tab to finish signing in.");
      setFailed(Boolean(result.error));
    }, 8000);
    return () => { channel?.close(); window.clearInterval(interval); window.clearTimeout(timeout); };
  }, [result, navigate, setAuth]);

  return <main className="container auth-page"><section className="panel auth-form">
    <span className="eyebrow green">KRIKBUZZ LIVE</span><h1>Google sign-in</h1>
    <p role={failed ? "alert" : "status"} className={failed ? "error" : "subtle"}>{status}</p>
    {canFinishHere && !result.error && <button type="button" className="btn full" onClick={finishHere}>Finish sign-in in this tab</button>}
    <Link to="/login" className="green">Return to sign in</Link>
  </section></main>;
}
