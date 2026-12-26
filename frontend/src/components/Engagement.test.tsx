import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Predict, Ask, Leaderboard } from "./Engagement";
import { useAuth } from "../stores/auth";
import { api } from "../services/api";
import type { Match } from "../types";
vi.mock("../services/api", () => ({
  api: { get: vi.fn(), post: vi.fn() },
  message: () => "Prediction locked",
}));
const match = {
  id: "demo",
  seq: 1,
  state: {
    cycleId: "demo-1",
    current: 1,
    innings: [{ number: 1, legal: 1, started: true, complete: false }],
  },
} as Match;
function view(node: React.ReactNode) {
  return render(
    <MemoryRouter>
      <QueryClientProvider
        client={
          new QueryClient({ defaultOptions: { queries: { retry: false } } })
        }
      >
        {node}
      </QueryClientProvider>
    </MemoryRouter>,
  );
}
beforeEach(() => {
  vi.clearAllMocks();
  useAuth.setState({ user: null });
  vi.mocked(api.get).mockResolvedValue({ data: [] });
});
describe("fan engagement", () => {
  it("requires authentication for predictions", () => {
    view(<Predict match={match} offline={false} />);
    expect(screen.getByRole("link", { name: "Sign in" })).toBeInTheDocument();
  });
  it("posts the exact upcoming over contract", async () => {
    useAuth.setState({
      user: { id: "u", name: "Fan", email: "f@e.co", role: "FAN" },
    });
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    view(<Predict match={match} offline={false} />);
    fireEvent.click(screen.getByRole("button", { name: /Lock in/ }));
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith("/api/matches/demo/predictions", {
        innings: 1,
        over: 2,
        bucket: "6-10",
      }),
    );
  });
  it("disables network actions offline", () => {
    useAuth.setState({
      user: { id: "u", name: "Fan", email: "f@e.co", role: "FAN" },
    });
    view(<Predict match={match} offline />);
    expect(screen.getByRole("button", { name: /Lock in/ })).toBeDisabled();
  });
  it("shows a real empty leaderboard", async () => {
    view(<Leaderboard />);
    expect(
      await screen.findByText("The first spot is waiting."),
    ).toBeInTheDocument();
  });
  it("submits questions and displays the verified sequence", async () => {
    useAuth.setState({
      user: { id: "u", name: "Fan", email: "f@e.co", role: "FAN" },
    });
    vi.mocked(api.post).mockResolvedValue({
      data: { answer: "India are 10/0.", seq: 5 },
    });
    view(<Ask offline={false} />);
    fireEvent.click(
      screen.getByRole("button", { name: /Who is the top scorer/ }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Ask" }));
    expect(await screen.findByText("India are 10/0.")).toBeInTheDocument();
    expect(screen.getByText(/snapshot · #5/)).toBeInTheDocument();
  });
});
