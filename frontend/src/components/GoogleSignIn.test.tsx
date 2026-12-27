import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import GoogleSignIn from "./GoogleSignIn";
import { api } from "../services/api";
import { googleStartUrl, prepareGoogleAttempt, storedGoogleAttempt } from "../services/googleAuth";
vi.mock("../services/api", () => ({ api: { get: vi.fn() } }));
vi.mock("../services/googleAuth", () => ({
  prepareGoogleAttempt: vi.fn(), storedGoogleAttempt: vi.fn(), googleStartUrl: vi.fn(),
  googleChannel: (flow: string) => flow, googleResultKey: (flow: string) => flow,
  validGoogleResult: () => false, resolveGoogleResult: vi.fn(),
}));
const attempt = { flow: "f".repeat(43), verifier: "v".repeat(43), challenge: "c".repeat(43), created: Date.now() };
const assign = vi.fn();
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.get).mockResolvedValue({ data: { clientId: "public-client", redirectEnabled: true } });
  vi.mocked(prepareGoogleAttempt).mockResolvedValue(attempt);
  vi.mocked(storedGoogleAttempt).mockReturnValue(attempt);
  vi.mocked(googleStartUrl).mockImplementation((_, mode) => "https://backend.example/start?mode=" + mode);
  vi.stubGlobal("location", { ...window.location, assign, origin: "http://localhost:3000" });
  Object.defineProperty(window, "matchMedia", { configurable: true, value: vi.fn(() => ({ matches: false })) });
});
describe("Google sign-in initiation", () => {
  async function ready() {
    render(<MemoryRouter><GoogleSignIn onError={vi.fn()} /></MemoryRouter>);
    const button = screen.getByRole("button", { name: /^Continue with Google$/ });
    await waitFor(() => expect(button).toBeEnabled());
    return button;
  }
  it("opens the popup synchronously during the click without another network operation", async () => {
    const open = vi.spyOn(window, "open").mockReturnValue({ close: vi.fn() } as unknown as Window);
    const button = await ready();
    const callsBeforeClick = vi.mocked(api.get).mock.calls.length;
    fireEvent.click(button);
    expect(open).toHaveBeenCalledWith("https://backend.example/start?mode=popup", "krikbuzz-google", expect.any(String));
    expect(api.get).toHaveBeenCalledTimes(callsBeforeClick);
    expect(assign).not.toHaveBeenCalled();
  });
  it("redirects in the same tab when the browser blocks the popup", async () => {
    vi.spyOn(window, "open").mockReturnValue(null);
    fireEvent.click(await ready());
    expect(assign).toHaveBeenCalledWith("https://backend.example/start?mode=redirect");
  });
  it("uses a same-tab redirect for mobile touch devices", async () => {
    Object.defineProperty(window, "matchMedia", { configurable: true, value: vi.fn(() => ({ matches: true })) });
    const open = vi.spyOn(window, "open");
    fireEvent.click(await ready());
    expect(open).not.toHaveBeenCalled();
    expect(assign).toHaveBeenCalledWith("https://backend.example/start?mode=redirect");
  });
  it("handles configuration network failures without breaking password login", async () => {
    vi.mocked(api.get).mockRejectedValue(new Error("offline"));
    render(<MemoryRouter><GoogleSignIn onError={vi.fn()} /></MemoryRouter>);
    await screen.findByText("Could not load Google sign-in. Please refresh or use email.");
    expect(screen.getByRole("button", { name: /^Continue with Google$/ })).toBeDisabled();
  });
});
