import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

describe("console action notifications", () => {
  it.each([
    ["admin-bookings.tsx", "Booking "],
    ["admin-accounts.tsx", "message"],
    ["admin-ratings.tsx", "Rating deleted."],
    ["admin-refunds.tsx", "Refund "],
    ["admin-promotions.tsx", "Promotion saved."],
    ["admin-tours.tsx", "Tour "],
  ])("%s publishes action confirmations through the shared toast", (file, text) => {
    const source = readFileSync(resolve(process.cwd(), "components", file), "utf8");
    expect(source).toContain('from "@/lib/flash"');
    expect(source).toMatch(new RegExp(`publishFlash\\([^\\n]*${text.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}`));
  });

  it("uses toasts for ordinary departure actions but keeps important outcomes persistent", () => {
    const source = readFileSync(resolve(process.cwd(), "components/admin/tour-departures-dialog.tsx"), "utf8");
    expect(source).toContain("else publishFlash(savedNotice)");
    expect(source).toContain('publishFlash("Departure deleted.")');
    expect(source).toContain('if (form.status === "CANCELLED") setNotice(savedNotice)');
    expect(source).toContain("public cache was not refreshed");
  });
});
