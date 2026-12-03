import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { CatalogPanel } from "./CatalogPanel";
import type { CatalogInstrument } from "../types";

const nvda: CatalogInstrument = {
  isin: "US67066G1040",
  exchange: "NASDAQ",
  currency: "USD",
  type: "STOCK",
  name: "NVIDIA",
  sector: "Technology",
  dataTicker: "NVDA",
  brokerId: null,
  active: true,
  tradable: false,
};
const etf: CatalogInstrument = { ...nvda, isin: "IE00B4L5Y983", type: "ETF", name: "World", brokerId: 15348, tradable: true };

function setup(catalog: CatalogInstrument[] = [nvda, etf], accepted = true) {
  const onAdd = vi.fn().mockResolvedValue(accepted);
  const onUpdate = vi.fn().mockResolvedValue(accepted);
  const onAudit = vi.fn();
  const onClose = vi.fn();
  render(<CatalogPanel catalog={catalog} busy={false} onAdd={onAdd} onUpdate={onUpdate} onAudit={onAudit} onClose={onClose} />);
  return { onAdd, onUpdate, onAudit, onClose, user: userEvent.setup() };
}

describe("CatalogPanel", () => {
  it("shows which instruments can be traded and which still lack the eToro id", () => {
    setup();
    expect(screen.getByText("Sin id de eToro")).toBeInTheDocument();
    expect(screen.getByText("Operable")).toBeInTheDocument();
  });

  it("says when the catalogue is empty", () => {
    setup([]);
    expect(screen.getByText("El catálogo está vacío.")).toBeInTheDocument();
  });

  it("validates a new instrument before sending it", async () => {
    const { user, onAdd } = setup();
    await user.click(screen.getByRole("button", { name: "Añadir instrumento" }));
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(screen.getByRole("alert")).toHaveTextContent("El ISIN son 12 caracteres");
    expect(screen.getByRole("alert")).toHaveTextContent("Escribe la bolsa");
    expect(screen.getByRole("alert")).toHaveTextContent("La moneda son tres letras");
    expect(screen.getByRole("alert")).toHaveTextContent("Escribe el nombre");
    expect(onAdd).not.toHaveBeenCalled();
  });

  it("adds an instrument without eToro id and closes the form when the server accepts it", async () => {
    const { user, onAdd } = setup([]);
    await user.click(screen.getByRole("button", { name: "Añadir instrumento" }));
    const form = screen.getByRole("form", { name: "Añadir instrumento" });
    await user.type(form.querySelector("input[placeholder='US67066G1040']")!, "us0378331005");
    await user.type(form.querySelector("input[placeholder='NASDAQ']")!, "nasdaq");
    await user.type(form.querySelector("input[placeholder='USD']")!, "usd");
    await user.type(form.querySelector("input[placeholder='NVDA']")!, "AAPL");
    await user.type(screen.getByLabelText("Nombre"), "Apple");
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(onAdd).toHaveBeenCalledWith({
      isin: "US0378331005",
      exchange: "NASDAQ",
      currency: "USD",
      type: "STOCK",
      name: "Apple",
      sector: "",
      dataTicker: "AAPL",
    });
    expect(screen.queryByRole("form", { name: "Añadir instrumento" })).not.toBeInTheDocument();
  });

  it("keeps the form open when the server refuses the change", async () => {
    const { user, onUpdate } = setup([nvda], false);
    await user.click(screen.getByRole("button", { name: "Editar US67066G1040" }));
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(onUpdate).toHaveBeenCalled();
    expect(screen.getByRole("form", { name: "Editar instrumento" })).toBeInTheDocument();
  });

  it("sets the eToro id and clears it when the field is emptied", async () => {
    const { user, onUpdate } = setup();
    await user.click(screen.getByRole("button", { name: "Editar US67066G1040" }));
    const id = screen.getByLabelText(/Id de eToro/);
    await user.type(id, "1137");
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(onUpdate).toHaveBeenLastCalledWith("US67066G1040", { name: "NVIDIA", sector: "Technology", dataTicker: "NVDA", brokerId: 1137 });

    await user.click(screen.getByRole("button", { name: "Editar IE00B4L5Y983" }));
    await user.clear(screen.getByLabelText(/Id de eToro/));
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(onUpdate).toHaveBeenLastCalledWith("IE00B4L5Y983", { name: "World", sector: "Technology", dataTicker: "NVDA", clearBrokerId: true });
  });

  it("rejects an eToro id that is not a positive integer", async () => {
    const { user, onUpdate } = setup();
    await user.click(screen.getByRole("button", { name: "Editar US67066G1040" }));
    await user.type(screen.getByLabelText(/Id de eToro/), "-4");
    await user.click(screen.getByRole("button", { name: "Guardar" }));
    expect(screen.getByRole("alert")).toHaveTextContent("entero positivo");
    expect(onUpdate).not.toHaveBeenCalled();
  });

  it("deactivates and activates with one click, and opens the history", async () => {
    const { user, onUpdate, onAudit } = setup([nvda, { ...etf, active: false }]);
    await user.click(screen.getByRole("button", { name: "Desactivar US67066G1040" }));
    expect(onUpdate).toHaveBeenLastCalledWith("US67066G1040", { active: false });
    await user.click(screen.getByRole("button", { name: "Activar IE00B4L5Y983" }));
    expect(onUpdate).toHaveBeenLastCalledWith("IE00B4L5Y983", { active: true });
    await user.click(screen.getByRole("button", { name: "Historial de US67066G1040" }));
    expect(onAudit).toHaveBeenCalledWith("US67066G1040");
  });
});
