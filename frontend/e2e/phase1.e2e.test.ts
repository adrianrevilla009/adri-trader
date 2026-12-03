import { describe, expect, it } from "vitest";
import { ApiError, createApi } from "../src/api";
import { client, env, totp } from "./helpers";

const PHRASE = "SWITCH TO PROD";

async function failure(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise;
  } catch (e) {
    expect(e).toBeInstanceOf(ApiError);
    return e as ApiError;
  }
  throw new Error("expected the call to fail");
}

describe("e2e phase 1: the real client against the real bot and database", () => {
  const api = client("e2e-one");

  it("rejects a wrong token and shows nothing", async () => {
    const bad = createApi(env("E2E_API_URL"), "not-the-token-0123456789");
    expect((await failure(bad.agents())).status).toBe(401);
  });

  it("starts in DEMO with the catalog, the instruments and the limits", async () => {
    const mode = await api.system();
    expect(mode.mode).toBe("DEMO");
    expect(mode.prodEnabled).toBe(true);
    expect((await api.strategies()).map((s) => s.id)).toEqual(
      expect.arrayContaining(["buy-and-hold", "trend", "momentum", "vol-target", "swing", "breakout"]),
    );
    expect((await api.instruments()).length).toBeGreaterThan(0);
    expect((await api.limits()).minimumCapital).toBe(40);
  });

  it("creates, changes, stops and resumes an agent and records every change", async () => {
    const [isin] = await api.instruments();
    const created = await api.createAgent({
      id: "e2e-trend",
      strategyId: "trend",
      params: { window: 100 },
      universe: [isin!],
      capital: 40,
      steps: [{ afterDays: 90, capital: 60 }],
    });
    expect(created).toMatchObject({ id: "e2e-trend", state: "ACTIVE", mode: "DEMO" });
    expect(created.params).toMatchObject({ window: 100 });

    expect((await api.updateAgent("e2e-trend", { capital: 50 })).capital).toBe(50);
    expect((await api.stopAgent("e2e-trend")).state).toBe("STOPPED");
    expect((await api.resumeAgent("e2e-trend")).state).toBe("ACTIVE");

    const audit = await api.audit("e2e-trend");
    expect(audit.map((a) => a.field)).toEqual(expect.arrayContaining(["created"]));
    expect(audit.length).toBeGreaterThanOrEqual(4);
    expect(audit.every((a) => a.actor === "api:e2e-one")).toBe(true);
  });

  it("refuses duplicates, a capital below the minimum, unknown agents and unknown instruments", async () => {
    const [isin] = await api.instruments();
    const base = { id: "e2e-trend", strategyId: "trend", universe: [isin!], capital: 40, params: {}, steps: [] };
    expect((await failure(api.createAgent(base))).status).toBe(409);
    expect((await failure(api.createAgent({ ...base, id: "e2e-poor", capital: 20 }))).status).toBe(400);
    expect((await failure(api.createAgent({ ...base, id: "e2e-bad", universe: ["XS0000000009"] }))).status).toBe(400); // not in the catalogue
    expect((await failure(api.stopAgent("ghost"))).status).toBe(404);
  });

  it("manages the instrument catalogue: add, set the eToro id, audit, and protect what an agent uses", async () => {
    const body = { isin: "US64110L1061", exchange: "NASDAQ", currency: "USD", type: "STOCK" as const, name: "Netflix", sector: "Technology", dataTicker: "NFLX" };
    const added = await api.addInstrument(body);
    expect(added).toMatchObject({ isin: body.isin, active: true, brokerId: null, tradable: false });
    expect((await api.instruments())).not.toContain(body.isin); // no eToro id yet: listed, not tradable
    expect((await failure(api.addInstrument(body))).status).toBe(409);

    const ready = await api.updateInstrument(body.isin, { brokerId: 900001 });
    expect(ready).toMatchObject({ brokerId: 900001, tradable: true });
    expect(await api.instruments()).toContain(body.isin);
    expect((await api.catalog()).map((i) => i.isin)).toContain(body.isin);
    expect((await api.instrumentAudit(body.isin)).every((a) => a.actor === "api:e2e-one")).toBe(true);

    const inUse = (await api.agents()).find((a) => a.id === "e2e-trend")!.universe[0]!;
    expect((await failure(api.updateInstrument(inUse, { active: false }))).status).toBe(409);
    expect((await api.updateInstrument(body.isin, { active: false })).tradable).toBe(false);
    expect((await failure(api.updateInstrument("US0000000000", { name: "x" }))).status).toBe(404);
  });

  it("enforces the scaling limits of ADR-0033 and never escalates before the time", async () => {
    const [isin] = await api.instruments();
    const limits = await api.limits();
    expect(limits).toMatchObject({ maxCapitalPerAgent: 100, maxGrowthFactor: 2, minDaysBetweenSteps: 90 });
    const base = { id: "e2e-scale", strategyId: "trend", universe: [isin!], capital: 40, params: {}, steps: [] };
    expect((await failure(api.createAgent({ ...base, capital: 101 }))).status).toBe(400);
    expect((await failure(api.createAgent({ ...base, steps: [{ afterDays: 30, capital: 60 }] }))).status).toBe(400);
    expect((await failure(api.createAgent({ ...base, steps: [{ afterDays: 90, capital: 81 }] }))).status).toBe(400);
    expect((await api.createAgent({ ...base, steps: [{ afterDays: 90, capital: 80 }] })).capital).toBe(40);
    expect((await failure(api.updateAgent("e2e-scale", { capital: 81 }))).status).toBe(400);
    expect((await failure(api.escalateAgent("e2e-scale"))).status).toBe(409);
    expect((await api.stopAgent("e2e-scale")).state).toBe("STOPPED");
  });

  it("never lets PROD be selected directly", async () => {
    expect((await failure(api.setMode("PROD"))).status).toBe(409);
    expect((await api.system()).mode).toBe("DEMO");
  });

  it("switches to PROD with a real MFA code, refuses to reuse it and goes back to DEMO", async () => {
    const secret = env("E2E_MFA_SECRET");
    const challenge = await api.requestProd();
    expect(challenge.confirmPhrase).toBe(PHRASE);

    // a wrong phrase spends the challenge even with a good code (failure 1 of 3)
    expect((await failure(api.confirmProd(challenge.challengeId, totp(secret), "switch to prod"))).status).toBe(403);
    expect((await api.system()).mode).toBe("DEMO");

    const second = await api.requestProd();
    const code = totp(secret);
    const prod = await api.confirmProd(second.challengeId, code, PHRASE);
    expect(prod.mode).toBe("PROD");

    expect((await api.setMode("DEMO")).mode).toBe("DEMO");

    const third = await api.requestProd();
    expect((await failure(api.confirmProd(third.challengeId, code, PHRASE))).status).toBe(403); // same code again (failure 2)
    expect((await api.system()).mode).toBe("DEMO");
  });

  it("locks the switch after repeated wrong codes", async () => {
    // the success of the previous test reset the counter, then it failed once (reused code): two more reach three
    for (let i = 0; i < 2; i++) {
      const c = await api.requestProd();
      expect((await failure(api.confirmProd(c.challengeId, "000000", PHRASE))).status).toBe(403);
    }

    const mode = await api.system();
    expect(mode.lockedUntil).not.toBeNull();
    expect((await failure(api.requestProd())).status).toBe(423);
    expect(mode.mode).toBe("DEMO");
  });
});
