// The invoice view reads GET /api/invoices/by-booking/{id} directly in both
// customer and admin mode. A missing record is an explicit UI state, never a
// printable "#pending / CARD" invoice.
export type InvoiceUiState = "ready" | "missing" | "error";

export type InvoiceNotice = { title: string; description: string };

export function invoiceUiState(
  invoice: unknown,
  options: { missing?: boolean; error?: string | null } = {},
): InvoiceUiState {
  if (options.error) return "error";
  if (options.missing || invoice == null) return "missing";
  return "ready";
}

export function invoiceNotice(
  state: InvoiceUiState,
  message: string | null,
): InvoiceNotice | null {
  if (state === "ready") return null;
  if (state === "missing") {
    return {
      title: "Invoice not found",
      description: "We could not find an invoice for this booking yet. Invoices are created once payment is received.",
    };
  }
  return {
    title: "Could not load the invoice",
    description: message ?? "Please try again.",
  };
}
