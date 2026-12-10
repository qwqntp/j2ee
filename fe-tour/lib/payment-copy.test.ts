import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import { CHECKOUT_PAYMENT_NOTICE } from "./checkout-copy";

function source(relative: string): string {
  return readFileSync(resolve(__dirname, "..", relative), "utf8");
}

describe("accurate payment copy", () => {
  it("does not call the live booking flow a demo", () => {
    expect(source("app/(public)/tours/[id]/page.tsx")).not.toContain("No online payment is taken in this demo.");
    expect(source("components/invoice-view.tsx")).not.toContain("This is a demo invoice for a demo booking experience.");
    expect(source("components/site-footer.tsx")).not.toContain("Checkout preview");
    expect(source("components/site-footer.tsx")).not.toContain("A demo booking experience.");
  });

  it("names the VNPay sandbox as the card handler", () => {
    expect(CHECKOUT_PAYMENT_NOTICE).toContain("VNPay sandbox");
    expect(source("app/(public)/tours/[id]/page.tsx")).toContain("{CHECKOUT_PAYMENT_NOTICE}");
    expect(source("components/invoice-view.tsx")).toContain("{CHECKOUT_PAYMENT_NOTICE}");
  });
});
