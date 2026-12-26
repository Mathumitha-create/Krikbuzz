import { test, expect } from "@playwright/test";
test("home, signup, live score, scorecard and assistant", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { name: /Every Ball/ })).toBeVisible();
  await page
    .getByRole("link", { name: "Watch live match", exact: true })
    .click();
  await expect(page.getByText("Ball-by-ball", { exact: true })).toBeVisible();
  await expect(page.locator(".connection")).toHaveText("Live");
  const first = await page.locator(".match-info").textContent();
  await page.waitForTimeout(4000);
  if (test.info().project.name === "desktop")
    expect(await page.locator(".match-info").textContent()).not.toEqual(first);
  await page.getByRole("tab", { name: "Scorecard", exact: true }).click();
  await expect(page.getByText("Full scorecard", { exact: true })).toBeVisible();
  await page.goto("/signup");
  await page.getByLabel("Full name").fill("Browser Fan");
  await page
    .getByLabel("Email address")
    .fill(`browser-${Date.now()}-${test.info().project.name}@example.com`);
  await page.getByLabel("Password", { exact: true }).fill("SecurePassword123!");
  await page.getByLabel("Confirm password").fill("SecurePassword123!");
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page).toHaveURL(/matches\/demo/);
  await page.getByRole("tab", { name: "✧ Ask the Match" }).click();
  const ask = page.locator(".centre-column .ask");
  await ask.getByRole("button", { name: /Who is the top scorer/ }).click();
  await ask.getByRole("button", { name: "Ask", exact: true }).click();
  await expect(ask.locator(".answer")).toContainText("top scorer");
  expect(
    await page.evaluate(() => document.documentElement.scrollWidth),
  ).toBeLessThanOrEqual(await page.evaluate(() => innerWidth));
});
test("offline saved score and reconnect", async ({ page, context }) => {
  await page.goto("/matches/demo");
  await expect(page.locator(".connection")).toHaveText("Live");
  await page.waitForTimeout(1500);
  const before = Number(
    (await page.locator(".match-info").textContent())?.match(
      /Latest delivery#(\d+)/,
    )?.[1],
  );
  await context.setOffline(true);
  await expect(
    page.getByText("You’re offline. Showing your saved scorecard."),
  ).toBeVisible();
  await expect(page.locator(".match-score")).toBeVisible();
  await page.waitForTimeout(5500);
  await context.setOffline(false);
  await expect(page.locator(".connection")).toHaveText("Live", {
    timeout: 15000,
  });
  await expect
    .poll(async () =>
      Number(
        (await page.locator(".match-info").textContent())?.match(
          /Latest delivery#(\d+)/,
        )?.[1],
      ),
    )
    .toBeGreaterThan(before);
});
