import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ArrowRight, ShieldCheck, Eye, EyeOff } from "lucide-react";
import { api, message } from "../services/api";
import GoogleSignIn from "../components/GoogleSignIn";
import { useAuth } from "../stores/auth";
export default function Auth({ signup = false }: { signup?: boolean }) {
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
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
        <GoogleSignIn onError={setError} />
        <div className="auth-divider">or continue with email</div>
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
          <span className="password-field">
          <input
            name="password"
            aria-label="Password"
            type={showPassword ? "text" : "password"}
            minLength={signup ? 12 : 1}
            maxLength={72}
            autoComplete={signup ? "new-password" : "current-password"}
            required
          />
          <button type="button" className="password-toggle" aria-label={showPassword ? "Hide password" : "Show password"} aria-pressed={showPassword} onClick={() => setShowPassword(!showPassword)}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button>
          </span>
        </label>
        {signup && (
          <>
            <small className="subtle">
              12–72 characters with upper/lowercase letters, a number and a
              symbol.
            </small>
            <label>
              Confirm password
              <span className="password-field">
              <input
                name="confirm"
                aria-label="Confirm password"
                type={showConfirm ? "text" : "password"}
                autoComplete="new-password"
                required
              />
              <button type="button" className="password-toggle" aria-label={showConfirm ? "Hide confirmation" : "Show confirmation"} aria-pressed={showConfirm} onClick={() => setShowConfirm(!showConfirm)}>{showConfirm ? <EyeOff size={18} /> : <Eye size={18} />}</button>
              </span>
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
