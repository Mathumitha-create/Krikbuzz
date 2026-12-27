import { test, expect } from "@playwright/test";
import { createHash } from "node:crypto";

test.describe("Google browser transport (provider responses simulated)", () => {
  async function mockProvider(context: import("@playwright/test").BrowserContext, cancel = false) {
    const modes: string[] = [];
    let challenge = "";
    let exchanges = 0;
    await context.route("**/api/auth/google/config", route => route.fulfill({ json: { clientId: "test-public-client", redirectEnabled: true } }));
    await context.route("**/api/auth/google/start?*", route => {
      const query = new URL(route.request().url()).searchParams;
      modes.push(query.get("mode")!); challenge = query.get("challenge")!;
      const result = cancel ? "error=cancelled" : "ticket=" + "t".repeat(43);
      return route.fulfill({ status: 302, headers: { location: "http://localhost:5173/auth/google/callback#"
        + result + "&flow=" + query.get("flow") + "&mode=" + query.get("mode") } });
    });
    await context.route("**/api/auth/google/exchange", route => {
      const body = route.request().postDataJSON();
      expect(Object.keys(body).sort()).toEqual(["ticket", "verifier"]);
      expect(createHash("sha256").update(body.verifier).digest("base64url")).toBe(challenge);
      exchanges++;
      return route.fulfill({ json: { token: "browser-test-session", user: { id: "test-fan", name: "Browser Fan", email: "fan@example.com", role: "FAN" } } });
    });
    return { modes, count: () => exchanges };
  }

  test("completes popup on desktop and same-tab redirect on mobile", async ({ page, context }, info) => {
    const flow = await mockProvider(context);
    await page.goto("/login");
    await page.getByRole("button", { name: "Continue with Google", exact: true }).click();
    await expect(page).toHaveURL(/\/matches\/demo/);
    expect(await page.evaluate(() => sessionStorage.getItem("token"))).toBe("browser-test-session");
    expect(flow.count()).toBe(1);
    expect(flow.modes).toEqual([info.project.name === "mobile" ? "redirect" : "popup"]);
    expect(page.url()).not.toContain("ticket");
  });

  test("completes when the popup loses its window opener", async ({ page, context }) => {
    await context.addInitScript(() => {
      if (window.location.pathname === "/auth/google/callback") window.opener = null;
    });
    const flow = await mockProvider(context);
    await page.goto("/login");
    await page.getByRole("button", { name: "Continue with Google", exact: true }).click();
    await expect(page).toHaveURL(/\/matches\/demo/);
    expect(flow.count()).toBe(1);
  });

  test("blocked popup automatically redirects without changing browser settings", async ({ page, context }) => {
    await page.addInitScript(() => { window.open = () => null; });
    const flow = await mockProvider(context);
    await page.goto("/login");
    await page.getByRole("button", { name: "Continue with Google", exact: true }).click();
    await expect(page).toHaveURL(/\/matches\/demo/);
    expect(flow.modes).toEqual(["redirect"]);
    expect(flow.count()).toBe(1);
  });

  test("cancellation keeps the user signed out and explains how to retry", async ({ page, context }) => {
    await page.addInitScript(() => { window.open = () => null; });
    const flow = await mockProvider(context, true);
    await page.goto("/login");
    await page.getByRole("button", { name: "Continue with Google", exact: true }).click();
    await expect(page.getByRole("alert")).toContainText("cancelled");
    expect(flow.count()).toBe(0);
    expect(await page.evaluate(() => sessionStorage.getItem("token"))).toBeNull();
    expect(page.url()).not.toContain("#");
  });
});
