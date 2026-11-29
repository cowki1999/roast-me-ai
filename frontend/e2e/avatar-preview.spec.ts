import { test, expect } from "@playwright/test";
import fs from "node:fs";
import path from "node:path";

const modelFile = path.resolve(
  "..",
  process.env.AVATAR_MODEL_PATH ?? "assets/avatar/keita.vrm",
);

test("without a model the page says where to put it", async ({ page }) => {
  await page.route("**/api/avatar/model", (route) =>
    route.fulfill({ status: 404, body: "none" }),
  );
  await page.goto("/avatar-preview");
  await expect(page.getByText("VRMモデルがまだありません")).toBeVisible();
  await expect(page.getByText("assets/avatar/keita.vrm に置いて")).toBeVisible();
  await expect(page.getByRole("button", { name: "▶ 声で話す" })).toBeDisabled();
});

test("a broken model is explained and playback is disabled", async ({
  page,
}) => {
  await page.route("**/api/avatar/model", (route) =>
    route.fulfill({ status: 200, body: "not a vrm" }),
  );
  await page.goto("/avatar-preview");
  await expect(
    page.getByRole("alert").filter({ hasText: "モデルを表示できませんでした" }),
  ).toBeVisible();
  await expect(page.getByRole("button", { name: "▶ 声で話す" })).toBeDisabled();
});

test("the preview, model and sample voice require authentication", async () => {
  for (const suffix of [
    "/avatar-preview",
    "/api/avatar/model",
    "/api/proxy/voice/sample",
  ])
    expect((await fetch("http://localhost:3000" + suffix)).status).toBe(401);
});

test("the rival's VRM moves its mouth and changes expression", async ({
  page,
}) => {
  test.skip(
    !fs.existsSync(modelFile),
    `No VRM at ${modelFile}; export one from VRoid Studio to run this check.`,
  );
  test.setTimeout(60000);
  const errors: string[] = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.goto("/avatar-preview");
  const stage = page.getByTestId("avatar-stage");
  await expect(stage).toHaveAttribute("data-ready", "true", { timeout: 30000 });
  await expect(stage.locator("canvas")).toBeVisible();
  await page.getByRole("button", { name: "呆れ" }).click();
  await expect(stage).toHaveAttribute("data-emotion", "unimpressed");
  await page.getByRole("button", { name: "口の形だけ試す（音なし）" }).click();
  await expect
    .poll(async () => Number(await stage.getAttribute("data-mouth")))
    .toBeGreaterThan(0.1);
  fs.mkdirSync("../artifacts", { recursive: true });
  await stage.screenshot({ path: "../artifacts/avatar-vrm.png" });
  await page.getByRole("button", { name: "停止" }).click();
  await expect(stage).toHaveAttribute("data-mouth", "0.000");
  expect(errors).toEqual([]);
});
