import { api, message } from "./api";
import type { User } from "../types";

export interface GoogleAttempt { flow: string; verifier: string; challenge: string; created: number }
export interface GoogleResult { flow: string; ticket?: string; error?: string; mode?: string }
export interface GoogleSession { token: string; user: User }
const prefix = "krikbuzz.google.flow.";
const exchanges = new Map<string, Promise<GoogleSession>>();
const tokenFormat = /^[A-Za-z0-9_-]{43}$/;
function encode(bytes: Uint8Array) {
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
export async function prepareGoogleAttempt(): Promise<GoogleAttempt> {
  const flow = encode(crypto.getRandomValues(new Uint8Array(32)));
  const verifier = encode(crypto.getRandomValues(new Uint8Array(32)));
  const challenge = encode(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier))));
  const attempt = { flow, verifier, challenge, created: Date.now() };
  for (let i = sessionStorage.length - 1; i >= 0; i--) {
    const key = sessionStorage.key(i);
    if (key?.startsWith(prefix)) {
      try { if (Date.now() - JSON.parse(sessionStorage.getItem(key) || "{}").created > 300000) sessionStorage.removeItem(key); }
      catch { sessionStorage.removeItem(key); }
    }
  }
  sessionStorage.setItem(prefix + flow, JSON.stringify(attempt));
  return attempt;
}
export function storedGoogleAttempt(flow: string): GoogleAttempt | null {
  if (!tokenFormat.test(flow)) return null;
  try {
    const attempt = JSON.parse(sessionStorage.getItem(prefix + flow) || "null");
    return attempt && tokenFormat.test(attempt.verifier) && Date.now() - attempt.created < 300000 ? attempt : null;
  } catch { return null; }
}
export function googleStartUrl(attempt: GoogleAttempt, mode: "popup" | "redirect") {
  return api.getUri({ url: "/api/auth/google/start", params: { challenge: attempt.challenge, flow: attempt.flow, mode } });
}
export function googleError(code?: string) {
  switch (code) {
    case "rate_limited": return "Too many sign-in attempts. Please wait a minute and try again.";
    case "cancelled": return "Google sign-in was cancelled. You can try again or use email.";
    case "account_exists": return "This email already has an account. Please sign in with your password.";
    case "invalid_state": return "Google sign-in expired or could not be verified. Please try again.";
    case "invalid_credential": return "Google could not verify your account. Please try again.";
    default: return "Google sign-in is temporarily unavailable. Please try again or use email.";
  }
}
export function validGoogleResult(value: unknown): value is GoogleResult {
  if (!value || typeof value !== "object") return false;
  const result = value as GoogleResult;
  return typeof result.flow === "string" && tokenFormat.test(result.flow)
    && ((typeof result.ticket === "string" && tokenFormat.test(result.ticket)) || typeof result.error === "string");
}
export function resolveGoogleResult(result: GoogleResult): Promise<GoogleSession> {
  if (!validGoogleResult(result)) return Promise.reject(new Error(googleError("invalid_state")));
  if (result.error) return Promise.reject(new Error(googleError(result.error)));
  const key = result.flow + ":" + result.ticket;
  const existing = exchanges.get(key);
  if (existing) return existing;
  const attempt = storedGoogleAttempt(result.flow);
  if (!attempt) return Promise.reject(new Error(googleError("invalid_state")));
  const exchange = api.post<GoogleSession>("/api/auth/google/exchange", { ticket: result.ticket, verifier: attempt.verifier })
    .then(({ data }) => {
      sessionStorage.removeItem(prefix + result.flow);
      return data;
    }).catch(error => { throw new Error(message(error)); })
    .finally(() => { exchanges.delete(key); });
  if (exchanges.size >= 8) exchanges.delete(exchanges.keys().next().value!);
  exchanges.set(key, exchange);
  return exchange;
}
export const googleChannel = (flow: string) => "krikbuzz.google." + flow;
export const googleResultKey = (flow: string) => "krikbuzz.google.result." + flow;
