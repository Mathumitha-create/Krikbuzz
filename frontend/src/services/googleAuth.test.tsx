import { webcrypto } from "node:crypto";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api } from "./api";
import { prepareGoogleAttempt, resolveGoogleResult, storedGoogleAttempt } from "./googleAuth";
vi.mock("./api", () => ({ api: { post: vi.fn() }, message: () => "Network error. Please try again." }));
beforeEach(() => {
  sessionStorage.clear();
  vi.stubGlobal("crypto", webcrypto);
  vi.mocked(api.post).mockReset();
});
describe("Google handoff verification", () => {
  it("prepares a verifier-bound challenge before clicking", async () => {
    const attempt = await prepareGoogleAttempt();
    expect(attempt.verifier).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(attempt.challenge).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(attempt.challenge).not.toBe(attempt.verifier);
    expect(storedGoogleAttempt(attempt.flow)).toEqual(attempt);
  });
  it("rejects missing browser state without sending a ticket to the backend", async () => {
    await expect(resolveGoogleResult({ flow: "a".repeat(43), ticket: "b".repeat(43) })).rejects.toThrow(/expired/);
    expect(api.post).not.toHaveBeenCalled();
  });
  it("redeems only once when React effects run twice and removes browser state", async () => {
    const attempt = await prepareGoogleAttempt();
    const session = { token: "application-token", user: { id: "fan", role: "FAN" } };
    vi.mocked(api.post).mockResolvedValue({ data: session });
    const result = { flow: attempt.flow, ticket: "t".repeat(43) };
    const first = resolveGoogleResult(result), second = resolveGoogleResult(result);
    expect(first).toBe(second);
    expect(await first).toEqual(session);
    expect(api.post).toHaveBeenCalledTimes(1);
    expect(api.post).toHaveBeenCalledWith("/api/auth/google/exchange", { ticket: result.ticket, verifier: attempt.verifier });
    expect(storedGoogleAttempt(attempt.flow)).toBeNull();
    await expect(resolveGoogleResult(result)).rejects.toThrow(/expired/);
  });
  it("handles cancellation and network errors", async () => {
    const attempt = await prepareGoogleAttempt();
    await expect(resolveGoogleResult({ flow: attempt.flow, error: "cancelled" })).rejects.toThrow(/cancelled/);
    vi.mocked(api.post).mockRejectedValue(new Error("offline"));
    await expect(resolveGoogleResult({ flow: attempt.flow, ticket: "n".repeat(43) })).rejects.toThrow(/Network error/);
  });
});
