import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { SiteFooter } from "../components/site-footer";
import { CHECKOUT_PAYMENT_NOTICE } from "./checkout-copy";

describe("checkout payment copy", () => {
  it("explains reservation, sandbox payment and real records", () => {
    expect(CHECKOUT_PAYMENT_NOTICE).toMatch(/no payment at booking time/i);
    expect(CHECKOUT_PAYMENT_NOTICE).toMatch(/pay later/i);
    expect(CHECKOUT_PAYMENT_NOTICE).toMatch(/VNPay sandbox/i);
    expect(CHECKOUT_PAYMENT_NOTICE).toMatch(/no live funds/i);
    expect(CHECKOUT_PAYMENT_NOTICE).toMatch(/booking and payment records are real/i);
  });

  it("shows the same accurate notice in the footer", () => {
    expect(renderToStaticMarkup(createElement(SiteFooter))).toContain(CHECKOUT_PAYMENT_NOTICE);
  });
});
