// Checkout creates real booking and payment records; the online gateway used by
// this deployment is the VNPay sandbox. Keep the wording consistent across the
// tour detail page, the printable invoice and the site footer.
export const ONLINE_PAYMENT_NOTICE =
  "Reserve now takes no payment at booking time — you pay later. When you choose online payment, it runs through the VNPay sandbox, so no live funds are transferred. Booking and payment records are real.";

export const INVOICE_PAYMENT_NOTICE =
  "This invoice reflects the booking and payment record stored for this trip. Online payments are processed in the VNPay sandbox; no live funds are transferred.";

export const CHECKOUT_LINK_LABEL = "Checkout";
