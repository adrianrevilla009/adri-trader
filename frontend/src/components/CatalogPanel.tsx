import { useState } from "react";
import type { AddInstrumentBody, CatalogInstrument, UpdateInstrumentBody } from "../types";

interface Props {
  catalog: CatalogInstrument[];
  busy: boolean;
  /** Each handler answers whether the server accepted the change; the form stays open when it did not. */
  onAdd: (body: AddInstrumentBody) => Promise<boolean>;
  onUpdate: (isin: string, body: UpdateInstrumentBody) => Promise<boolean>;
  onAudit: (isin: string) => void;
  onClose: () => void;
}

interface Draft {
  isin: string;
  exchange: string;
  currency: string;
  type: "ETF" | "STOCK";
  name: string;
  sector: string;
  dataTicker: string;
  brokerId: string;
}

const EMPTY: Draft = { isin: "", exchange: "", currency: "", type: "STOCK", name: "", sector: "", dataTicker: "", brokerId: "" };
const ISIN_PATTERN = /^[A-Z]{2}[A-Z0-9]{9}[0-9]$/;

function draftOf(i: CatalogInstrument): Draft {
  return {
    isin: i.isin,
    exchange: i.exchange,
    currency: i.currency,
    type: i.type,
    name: i.name,
    sector: i.sector,
    dataTicker: i.dataTicker,
    brokerId: i.brokerId === null ? "" : String(i.brokerId),
  };
}

/**
 * The instrument catalogue (ADR-0034): the stocks and ETFs an agent universe may use. The server validates everything;
 * the checks here only save a round trip. An instrument without an eToro id is listed but cannot be traded yet.
 */
export function CatalogPanel({ catalog, busy, onAdd, onUpdate, onAudit, onClose }: Props) {
  const [editing, setEditing] = useState<string | "new" | null>(null);
  const [draft, setDraft] = useState<Draft>(EMPTY);
  const [errors, setErrors] = useState<string[]>([]);

  function open(target: string | "new") {
    const current = catalog.find((i) => i.isin === target);
    setDraft(current === undefined ? EMPTY : draftOf(current));
    setErrors([]);
    setEditing(target);
  }

  function set<K extends keyof Draft>(key: K, value: Draft[K]) {
    setDraft((d) => ({ ...d, [key]: value }));
  }

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const found: string[] = [];
    const adding = editing === "new";
    if (adding && !ISIN_PATTERN.test(draft.isin)) {
      found.push("El ISIN son 12 caracteres: dos letras, nueve letras o números y un dígito.");
    }
    if (adding && draft.exchange.trim() === "") {
      found.push("Escribe la bolsa (por ejemplo XETRA o NASDAQ).");
    }
    if (adding && !/^[A-Za-z]{3}$/.test(draft.currency)) {
      found.push("La moneda son tres letras (por ejemplo EUR o USD).");
    }
    if (draft.name.trim() === "") {
      found.push("Escribe el nombre.");
    }
    const brokerId = draft.brokerId.trim() === "" ? null : Number(draft.brokerId);
    if (brokerId !== null && (!Number.isInteger(brokerId) || brokerId <= 0)) {
      found.push("El id de eToro es un entero positivo (o vacío si aún no se ha comprobado).");
    }
    setErrors(found);
    if (found.length > 0) {
      return;
    }
    let accepted: boolean;
    if (adding) {
      accepted = await onAdd({
        isin: draft.isin,
        exchange: draft.exchange.trim(),
        currency: draft.currency.toUpperCase(),
        type: draft.type,
        name: draft.name.trim(),
        sector: draft.sector.trim(),
        dataTicker: draft.dataTicker.trim(),
        ...(brokerId !== null ? { brokerId } : {}),
      });
    } else {
      const body: UpdateInstrumentBody = {
        name: draft.name.trim(),
        sector: draft.sector.trim(),
        dataTicker: draft.dataTicker.trim(),
        ...(brokerId !== null ? { brokerId } : { clearBrokerId: true }),
      };
      accepted = await onUpdate(editing as string, body);
    }
    if (accepted) {
      setEditing(null);
    }
  }

  return (
    <section className="card" aria-label="Catálogo de instrumentos">
      <div className="row between">
        <h2>Catálogo de instrumentos</h2>
        <div className="row">
          <button className="primary" disabled={busy} onClick={() => open("new")}>
            Añadir instrumento
          </button>
          <button onClick={onClose}>Cerrar</button>
        </div>
      </div>
      <p className="hint">
        Solo se pueden usar en un agente los instrumentos activos y con id de eToro. Sin id (sin comprobar) quedan en la lista pero no operan.
      </p>

      {catalog.length === 0 ? (
        <p className="empty">El catálogo está vacío.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>ISIN</th>
              <th>Nombre</th>
              <th>Tipo</th>
              <th>Bolsa</th>
              <th>Moneda</th>
              <th>Sector</th>
              <th>Ticker</th>
              <th className="num">Id eToro</th>
              <th>Estado</th>
              <th>Acciones</th>
            </tr>
          </thead>
          <tbody>
            {catalog.map((i) => (
              <tr key={i.isin}>
                <td className="isins">{i.isin}</td>
                <td>
                  <strong>{i.name}</strong>
                </td>
                <td>{i.type}</td>
                <td>{i.exchange}</td>
                <td>{i.currency}</td>
                <td>{i.sector}</td>
                <td>{i.dataTicker}</td>
                <td className="num">{i.brokerId ?? "—"}</td>
                <td>
                  <span className={i.tradable ? "pill ok" : "pill off"}>
                    {!i.active ? "Inactivo" : i.tradable ? "Operable" : "Sin id de eToro"}
                  </span>
                </td>
                <td className="row">
                  <button disabled={busy} onClick={() => open(i.isin)} aria-label={`Editar ${i.isin}`}>
                    Editar
                  </button>
                  <button
                    disabled={busy}
                    onClick={() => void onUpdate(i.isin, { active: !i.active })}
                    aria-label={`${i.active ? "Desactivar" : "Activar"} ${i.isin}`}
                  >
                    {i.active ? "Desactivar" : "Activar"}
                  </button>
                  <button disabled={busy} onClick={() => onAudit(i.isin)} aria-label={`Historial de ${i.isin}`}>
                    Historial
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {editing !== null && (
        <form className="form" noValidate onSubmit={(e) => void submit(e)} aria-label={editing === "new" ? "Añadir instrumento" : "Editar instrumento"}>
          <h3>{editing === "new" ? "Añadir instrumento" : `Editar ${editing}`}</h3>
          <label>
            ISIN
            <input value={draft.isin} onChange={(e) => set("isin", e.target.value.toUpperCase())} disabled={editing !== "new"} placeholder="US67066G1040" />
          </label>
          <label>
            Tipo
            <select value={draft.type} onChange={(e) => set("type", e.target.value as "ETF" | "STOCK")} disabled={editing !== "new"}>
              <option value="STOCK">Acción</option>
              <option value="ETF">ETF</option>
            </select>
          </label>
          <label>
            Bolsa
            <input value={draft.exchange} onChange={(e) => set("exchange", e.target.value.toUpperCase())} disabled={editing !== "new"} placeholder="NASDAQ" />
          </label>
          <label>
            Moneda
            <input value={draft.currency} onChange={(e) => set("currency", e.target.value.toUpperCase())} disabled={editing !== "new"} placeholder="USD" />
          </label>
          <label>
            Nombre
            <input value={draft.name} onChange={(e) => set("name", e.target.value)} />
          </label>
          <label>
            Sector
            <input value={draft.sector} onChange={(e) => set("sector", e.target.value)} />
          </label>
          <label>
            Ticker de datos (Yahoo)
            <input value={draft.dataTicker} onChange={(e) => set("dataTicker", e.target.value)} placeholder="NVDA" />
          </label>
          <label>
            Id de eToro
            <input value={draft.brokerId} onChange={(e) => set("brokerId", e.target.value)} inputMode="numeric" />
            <span className="hint">Vacío mientras no se haya comprobado en la cuenta demo.</span>
          </label>
          {errors.length > 0 && (
            <ul className="errors" role="alert">
              {errors.map((e) => (
                <li key={e}>{e}</li>
              ))}
            </ul>
          )}
          <div className="row">
            <button type="submit" className="primary" disabled={busy}>
              Guardar
            </button>
            <button type="button" onClick={() => setEditing(null)}>
              Cancelar
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
