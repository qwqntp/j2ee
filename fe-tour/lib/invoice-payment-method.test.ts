import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

function source(): string {
  return readFileSync(resolve(__dirname, "..", "components/invoice-view.tsx"), "utf8");
}

describe("invoice payment method display", () => {
  it("shows Unknown instead of CARD when the payment method is missing", () => {
    const text = source();

    expect(text).toContain('invoice?.paymentMethod || "Unknown"');
    expect(text).not.toContain('?? "CARD"');
  });
});