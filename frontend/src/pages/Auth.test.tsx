import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import Auth from "./Auth";
vi.mock("../components/GoogleSignIn", () => ({ default: () => <div>Continue with Google</div> }));
describe("password visibility", () => {
  it("toggles the login password without submitting", () => {
    render(<MemoryRouter><Auth /></MemoryRouter>);
    const password = screen.getByLabelText("Password");
    expect(password).toHaveAttribute("type", "password");
    fireEvent.click(screen.getByRole("button", { name: "Show password" }));
    expect(password).toHaveAttribute("type", "text");
    fireEvent.click(screen.getByRole("button", { name: "Hide password" }));
    expect(password).toHaveAttribute("type", "password");
  });
  it("toggles signup password and confirmation independently", () => {
    render(<MemoryRouter><Auth signup /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Show confirmation" }));
    expect(screen.getByLabelText("Confirm password")).toHaveAttribute("type", "text");
    expect(screen.getByLabelText("Password")).toHaveAttribute("type", "password");
  });
});
