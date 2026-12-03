/** Shapes of the JSON the backend sends (AgentsApiServer, ADR-0030). */
export interface Param {
  name: string;
  description: string;
  defaultValue: number;
  min: number;
  max: number;
  integer: boolean;
}

export interface Strategy {
  id: string;
  name: string;
  description: string;
  params: Param[];
}

export interface Step {
  afterDays: number;
  capital: number;
}

export type AgentState = "ACTIVE" | "STOPPED";

export interface Agent {
  id: string;
  strategyId: string;
  params: Record<string, number>;
  universe: string[];
  capital: number;
  steps: Step[];
  mode: string;
  state: AgentState;
}

export interface AuditEntry {
  agentId: string;
  actor: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
}

export interface ModeInfo {
  mode: string;
  available: string[];
  /** The PROD switch feature flag of the server (off by default). */
  prodEnabled: boolean;
  /** ISO instant until which PROD confirmations are refused, or null. */
  lockedUntil: string | null;
  /** What the person must type to confirm the switch. */
  confirmPhrase: string;
}

/** Step one of the switch to PROD: a one-use challenge that expires. */
export interface ProdChallenge {
  challengeId: string;
  expiresAt: string;
  confirmPhrase: string;
}

export interface Limits {
  minimumCapital: number;
  minOrderAmount: number;
  maxWeightPerAsset: number;
  /** Ceiling of the capital of one agent (ADR-0033). */
  maxCapitalPerAgent: number;
  /** The most a capital may be multiplied by in one step or raise. */
  maxGrowthFactor: number;
  /** The least days between two escalation steps (the first counts from the start). */
  minDaysBetweenSteps: number;
}

/** Body of POST /api/agents. */
export interface CreateAgentBody {
  id: string;
  strategyId: string;
  params: Record<string, number>;
  universe: string[];
  capital: number;
  steps: Step[];
}

/** Body of PUT /api/agents/{id}: only what changes. */
export interface UpdateAgentBody {
  params?: Record<string, number>;
  universe?: string[];
  capital?: number;
  steps?: Step[];
}

/** A catalogue entry (ADR-0034). `brokerId` is null while the eToro id is unchecked; only `tradable` ones can be traded. */
export interface CatalogInstrument {
  isin: string;
  exchange: string;
  currency: string;
  type: "ETF" | "STOCK";
  name: string;
  sector: string;
  dataTicker: string;
  brokerId: number | null;
  active: boolean;
  tradable: boolean;
}

/** One audited change of a catalogue entry. */
export interface CatalogAuditEntry {
  isin: string;
  actor: string;
  field: string;
  oldValue: string | null;
  newValue: string | null;
}

/** Body of POST /api/catalog. */
export interface AddInstrumentBody {
  isin: string;
  exchange: string;
  currency: string;
  type: "ETF" | "STOCK";
  name: string;
  sector: string;
  dataTicker: string;
  brokerId?: number;
  active?: boolean;
}

/** Body of PUT /api/catalog/{isin}: only what changes. ISIN, exchange, currency and type cannot change. */
export interface UpdateInstrumentBody {
  name?: string;
  sector?: string;
  dataTicker?: string;
  brokerId?: number;
  clearBrokerId?: boolean;
  active?: boolean;
}
