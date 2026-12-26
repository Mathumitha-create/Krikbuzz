import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ArrowRight, ShieldCheck } from "lucide-react";
import { api, message } from "../services/api";
import { useAuth } from "../stores/auth";
export default function Auth({ signup = false }: { signup?: boolean }) {
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const auth = useAuth();
  const nav = useNavigate();
  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const f = new FormData(e.currentTarget);
    if (signup && f.get("password") !== f.get("confirm")) {
      setError("Passwords do not match.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      const r = await api.post(
        `/api/auth/${signup ? "signup" : "login"}`,
        Object.fromEntries(f),
      );
      auth.set(r.data.token, r.data.user);
      nav("/matches/demo");
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="container auth-page">
      <div className="auth-intro">
        <div className="eyebrow green">YOUR MATCHDAY STARTS HERE</div>
        <h1>
          A seat in the
          <br />
          <span>cricket community.</span>
        </h1>
        <p>
          Make your predictions. Join the conversation.
          <br />
          Experience every ball together.
        </p>
        <span className="subtle">
          <ShieldCheck size={16} /> Scores are always free to follow.
        </span>
      </div>
      <form className="panel auth-form" onSubmit={submit}>
        <span className="eyebrow green">KRIKBUZZ LIVE</span>
        <h2>{signup ? "Join the game." : "Welcome back."}</h2>
        <p className="subtle">
          {signup
            ? "Create your free fan account."
            : "Sign in to your fan account."}
        </p>
        {signup && (
          <label>
            Full name
            <input name="name" autoComplete="name" maxLength={100} required />
          </label>
        )}
        <label>
          Email address
          <input
            name="email"
            type="email"
            autoComplete="email"
            maxLength={254}
            required
          />
        </label>
        <label>
          Password
          <input
            name="password"
            type="password"
            minLength={signup ? 12 : 1}
            maxLength={72}
            autoComplete={signup ? "new-password" : "current-password"}
            required
          />
        </label>
        {signup && (
          <>
            <small className="subtle">
              12–72 characters with upper/lowercase letters, a number and a
              symbol.
            </small>
            <label>
              Confirm password
              <input
                name="confirm"
                type="password"
                autoComplete="new-password"
                required
              />
            </label>
          </>
        )}
        {error && (
          <p role="alert" className="error">
            {error}
          </p>
        )}
        <button className="btn full" disabled={busy}>
          {busy ? "Please wait…" : signup ? "Create account" : "Sign in"}
          <ArrowRight size={17} />
        </button>
        <p className="subtle">
          {signup ? "Already a fan?" : "New to the community?"}{" "}
          <Link to={signup ? "/login" : "/signup"} className="green">
            {signup ? "Sign in" : "Create account"}
          </Link>
        </p>
      </form>
    </main>
  );
}
