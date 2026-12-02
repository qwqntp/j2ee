import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { SiteFooter } from "../components/site-footer";
import {
  CHECKOUT_LINK_LABEL,
  INVOICE_PAYMENT_NOTICE,
  ONLINE_PAYMENT_NOTICE,
} from "./checkout-copy";

describe("checkout copy", () => {
  it("states that reserve only takes no payment at booking time and describes the VNPay sandbox", () => {
    expect(ONLINE_PAYMENT_NOTICE).toMatch(/reserve now/i);
    expect(ONLINE_PAYMENT_NOTICE).toMatch(/no payment at booking time/i);
    expect(ONLINE_PAYMENT_NOTICE).toMatch(/pay later/i);
    expect(ONLINE_PAYMENT_NOTICE).toMatch(/booking/i);
    expect(ONLINE_PAYMENT_NOTICE).toMatch(/payment/i);
    expect(ONLINE_PAYMENT_NOTICE).toContain("sandbox");
    expect(ONLINE_PAYMENT_NOTICE).not.toMatch(/no online payment is taken|demo/i);
  });

  it("describes an invoice backed by a stored payment record, not a fake payment", () => {
    expect(INVOICE_PAYMENT_NOTICE).toContain("payment");
    expect(INVOICE_PAYMENT_NOTICE).toContain("sandbox");
    expect(INVOICE_PAYMENT_NOTICE).not.toMatch(/no real payment|demo invoice/i);
  });

  it("does not call the real checkout page a preview", () => {
    expect(CHECKOUT_LINK_LABEL).toBe("Checkout");
    expect(CHECKOUT_LINK_LABEL).not.toContain("preview");
  });

  it("does not describe the real booking site as a demo in the footer", () => {
    const html = renderToStaticMarkup(createElement(SiteFooter));
    expect(html).not.toMatch(/demo booking experience/i);
    expect(html).toContain("Bookings are real; online payments use the VNPay sandbox.");
  });
});
