import { expect, test } from "@playwright/test";
import { env, totp } from "../e2e/helpers";

// One long journey in a real browser: log in, create, stop and resume an agent, wrong then right MFA, back to DEMO.
test("the screen works end to end in a real browser", async ({ page }) => {
  const token = env("E2E_API_TOKEN");
  const secret = env("E2E_MFA_SECRET");
  page.on("dialog", (d) => void d.accept()); // the "go back to DEMO" confirmation

  // wrong token first: the screen must say so and stay on the gate
  await page.goto("/");
  await page.getByLabel("Token").fill("not-the-token-0123456789");
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByRole("alert")).toContainText("Token incorrecto");

  await page.getByLabel("Token").fill(token);
  await page.getByRole("button", { name: "Entrar" }).click();
  await expect(page.getByRole("heading", { name: "Agentes de trading" })).toBeVisible();
  await expect(page.getByLabel("Modo")).toContainText("DEMO");

  // create
  await page.getByRole("button", { name: "Crear agente" }).click();
  const form = page.getByRole("form", { name: "Crear agente" });
  await form.getByLabel("Identificador").fill("ui-hold");
  await form.getByLabel("Estrategia").selectOption("buy-and-hold");
  await form.getByLabel("IE00B4L5Y983").check();
  await form.getByLabel("Capital", { exact: true }).fill("40");
  await form.getByRole("button", { name: "Crear agente" }).click();
  const row = page.getByRole("row", { name: /ui-hold/ });
  await expect(row).toContainText("buy-and-hold");

  // stop and resume
  await page.getByRole("button", { name: "Parar ui-hold" }).click();
  await expect(page.getByRole("button", { name: "Reanudar ui-hold" })).toBeVisible();
  await page.getByRole("button", { name: "Reanudar ui-hold" }).click();
  await expect(page.getByRole("button", { name: "Parar ui-hold" })).toBeVisible();

  // the audit trail shows the changes
  await page.getByRole("button", { name: "Historial de ui-hold" }).click();
  await expect(page.getByText("ui-hold").first()).toBeVisible();
  await page.getByRole("button", { name: /Volver|Cerrar/ }).first().click();

  // PROD: warnings need the three checks
  await page.getByRole("button", { name: "Cambiar a PROD…" }).click();
  const dialog = page.getByRole("dialog");
  const ask = dialog.getByRole("button", { name: "Pedir confirmación" });
  await expect(ask).toBeDisabled();
  for (const box of await dialog.getByRole("checkbox").all()) {
    await box.check();
  }
  await ask.click();

  // a wrong code is refused by the server with the generic message and does not switch
  await dialog.getByLabel("Código MFA").fill("000000");
  await dialog.getByLabel(/Escribe/).fill("SWITCH TO PROD");
  await dialog.getByRole("button", { name: "Continuar" }).click();
  await dialog.getByRole("button", { name: "Sí, cambiar a PROD ahora" }).click();
  await expect(page.getByRole("alert").first()).toBeVisible();
  await expect(page.getByLabel("Modo")).toContainText("DEMO");

  // second attempt with the real code
  await page.getByRole("button", { name: "Cambiar a PROD…" }).click();
  for (const box of await page.getByRole("dialog").getByRole("checkbox").all()) {
    await box.check();
  }
  await page.getByRole("button", { name: "Pedir confirmación" }).click();
  await page.getByLabel("Código MFA").fill(totp(secret));
  await page.getByLabel(/Escribe/).fill("SWITCH TO PROD");
  await page.getByRole("button", { name: "Continuar" }).click();
  await page.getByRole("button", { name: "Sí, cambiar a PROD ahora" }).click();

  await expect(page.getByRole("status")).toContainText("MODO PROD ACTIVO");
  await expect(page.getByLabel("Modo")).toContainText("PROD");

  // and back to DEMO without MFA
  await page.getByRole("button", { name: "Volver a DEMO" }).click();
  await expect(page.getByLabel("Modo")).toContainText("DEMO");
  await expect(page.getByRole("status")).toHaveCount(0);

  // the token lives only in this tab: leaving clears it
  await page.getByRole("button", { name: "Salir" }).click();
  await expect(page.getByLabel("Token")).toBeVisible();
  expect(await page.evaluate(() => sessionStorage.length)).toBe(0);
});
