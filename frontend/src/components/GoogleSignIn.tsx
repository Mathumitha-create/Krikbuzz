import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { api, message } from "../services/api";
import { useAuth } from "../stores/auth";

type GoogleIdentity = {
  initialize: (options: { client_id: string; callback: (response: { credential: string }) => void }) => void;
  renderButton: (element: HTMLElement, options: Record<string, string | number>) => void;
};
declare global {
  interface Window { google?: { accounts: { id: GoogleIdentity } } }
}
let scriptReady: Promise<void> | undefined;
function loadGoogle() {
  if (window.google) return Promise.resolve();
  if (!scriptReady) scriptReady = new Promise<void>((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.onload = () => resolve();
    script.onerror = () => { scriptReady = undefined; script.remove(); reject(new Error("Google sign-in could not load. Please use email or try again later.")); };
    document.head.appendChild(script);
  });
  return scriptReady;
}
export default function GoogleSignIn({ onError }: { onError: (error: string) => void }) {
  const container = useRef<HTMLDivElement>(null);
  const [status, setStatus] = useState("Loading Google sign-in…");
  const navigate = useNavigate();
  const setAuth = useAuth((state) => state.set);
  useEffect(() => {
    let active = true;
    async function setup() {
      try {
        const { data } = await api.get<{ clientId: string }>("/api/auth/google/config");
        if (!active) return;
        if (!data.clientId) { setStatus("Google sign-in is not available yet."); return; }
        await loadGoogle();
        if (!active || !container.current || !window.google) return;
        window.google.accounts.id.initialize({
          client_id: data.clientId,
          callback: async ({ credential }) => {
            if (!active) return;
            onError("");
            setStatus("Signing in…");
            try {
              const { data } = await api.post("/api/auth/google", { credential });
              if (!active) return;
              setAuth(data.token, data.user);
              navigate("/matches/demo");
            } catch (error) { if (active) { setStatus(""); onError(message(error)); } }
          },
        });
        setStatus("");
        window.google.accounts.id.renderButton(container.current, { theme: "outline", size: "large", text: "continue_with", width: Math.min(340, container.current.clientWidth) });
      } catch (error) { if (active) setStatus(error instanceof Error ? error.message : "Google sign-in is unavailable."); }
    }
    void setup();
    return () => { active = false; };
  }, [navigate, onError, setAuth]);
  return <><div className="google-signin" ref={container} /><p className="subtle" role="status">{status}</p></>;
}
