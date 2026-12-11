import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { AdminGateContent, ADMIN_ACCESS_CHECK_TIMEOUT_MS, adminRootRedirect, isAdminGateChecking } from "../components/admin-gate";
import { adminBookingActionConfirmation } from "../components/admin-bookings";
import { AdminConfirmDialog } from "../components/admin/admin-confirm-dialog";
import { adminRatingDeleteConfirmation } from "../components/admin-ratings";
import { formatPrice } from "./format";
import type { AuthSession } from "./types";

vi.mock("@/lib/admin-session", () => ({ getAdminRecheckAt: vi.fn() }));
vi.mock("@/lib/admin-permissions", async () => import("./admin-permissions"));
vi.mock("@/lib/auth", () => ({ ensureSession: vi.fn(), getStoredSession: vi.fn(), useSession: vi.fn() }));

const session = (roleName: string, id = 7) => ({ accessToken: "fixture", account: { id, roleName } }) as AuthSession;
const booking = { bookingCode: "BK-42", totalAmount: 1_500_000 };

describe("admin booking action confirmations", () => {
  it("records cash with the exact booking total shown", () => {
    const confirmation = adminBookingActionConfirmation(booking, "CASH");
    expect(confirmation.title).toBe("Record cash payment?");
    expect(confirmation.confirmLabel).toBe("Record cash");
    expect(confirmation.consequence).toContain(formatPrice(booking.totalAmount));
    expect(confirmation.consequence).toContain("BK-42");
  });

  it.each([
    ["CONFIRMED", "Confirm booking?", "Confirm booking"],
    ["COMPLETED", "Complete booking?", "Complete booking"],
    ["CANCELLED", "Cancel booking?", "Cancel booking"],
  ] as const)("describes the %s action", (kind, title, confirmLabel) => {
    const confirmation = adminBookingActionConfirmation(booking, kind);
    expect(confirmation.title).toBe(title);
    expect(confirmation.confirmLabel).toBe(confirmLabel);
    expect(confirmation.consequence).toContain("BK-42");
  });

  it("warns that cancelling cannot be undone", () => {
    expect(adminBookingActionConfirmation(booking, "CANCELLED").consequence).toContain("cannot be undone");
  });

  it("marks only cancel as destructive", () => {
    expect(adminBookingActionConfirmation(booking, "CANCELLED").destructive).toBe(true);
    expect(adminBookingActionConfirmation(booking, "CONFIRMED").destructive).toBe(false);
    expect(adminBookingActionConfirmation(booking, "COMPLETED").destructive).toBe(false);
    expect(adminBookingActionConfirmation(booking, "CASH").destructive).toBe(false);
  });
});

describe("admin confirm dialog tones", () => {
  const base = { title: "Confirm booking?", target: "BK-42", consequence: "Booking BK-42 will be confirmed.", confirmLabel: "Confirm booking", onDismiss: () => {}, onConfirm: () => {} };

  it("uses a check icon and primary button for non-destructive actions", () => {
    const html = renderToStaticMarkup(<AdminConfirmDialog {...base} destructive={false} />);
    expect(html).toContain("M4 12.5 9.5 18 20 6.5");
    expect(html).toContain("is-neutral");
    expect(html).toContain("btn-primary");
    expect(html).not.toContain("admin-destructive");
  });

  it("defaults to the delete icon and destructive button", () => {
    const html = renderToStaticMarkup(<AdminConfirmDialog {...base} />);
    expect(html).toContain("M4 7h16");
    expect(html).toContain("admin-destructive");
  });
});

describe("admin rating delete confirmation", () => {
  it("identifies the rating being deleted", () => {
    const confirmation = adminRatingDeleteConfirmation({ tourId: 9, accountUsername: "mai", comment: "Great trip" });
    expect(confirmation.title).toBe("Delete rating?");
    expect(confirmation.confirmLabel).toBe("Delete rating");
    expect(confirmation.target).toContain("mai");
    expect(confirmation.target).toContain("tour 9");
    expect(confirmation.target).toContain("Great trip");
  });

  it("truncates long comments and tolerates a missing comment", () => {
    const long = adminRatingDeleteConfirmation({ tourId: 9, accountUsername: "mai", comment: "x".repeat(300) });
    expect(long.target.length).toBeLessThan(220);
    expect(adminRatingDeleteConfirmation({ tourId: 9, accountUsername: "mai", comment: null }).target).toBe("mai — tour 9");
  });
});

describe("admin gate bounded wait and staff redirect", () => {
  it("is checking while the session is unresolved or accounts mismatch", () => {
    expect(isAdminGateChecking(undefined, null)).toBe(true);
    expect(isAdminGateChecking(session("ROLE_STAFF"), session("ROLE_STAFF", 8))).toBe(true);
    expect(isAdminGateChecking(session("ROLE_STAFF"), session("ROLE_STAFF"))).toBe(false);
    expect(isAdminGateChecking(null, null)).toBe(false);
    expect(ADMIN_ACCESS_CHECK_TIMEOUT_MS).toBeGreaterThan(0);
  });

  it("shows an error with retry after the bounded wait instead of hanging", () => {
    const html = renderToStaticMarkup(
      <AdminGateContent session={undefined} stored={null} getSession={async () => null} timedOut onRetry={() => undefined}>
        <p>Workspace</p>
      </AdminGateContent>,
    );
    expect(html).toContain("Could not verify admin access");
    expect(html).toContain("Retry");
    expect(html).not.toContain("Workspace");
    expect(html).not.toContain("Checking admin access");
  });

  it("keeps the checking state before the timeout elapses", () => {
    const html = renderToStaticMarkup(
      <AdminGateContent session={undefined} stored={null} getSession={async () => null}>
        <p>Workspace</p>
      </AdminGateContent>,
    );
    expect(html).toContain("Checking admin access");
  });

  it("redirects staff from the admin root to bookings", () => {
    expect(adminRootRedirect("ROLE_STAFF", "/admin")).toBe("/admin/bookings");
    expect(adminRootRedirect("ROLE_STAFF", "/admin/")).toBe("/admin/bookings");
    expect(adminRootRedirect("ROLE_ADMIN", "/admin")).toBeNull();
    expect(adminRootRedirect("ROLE_STAFF", "/admin/bookings")).toBeNull();
    expect(adminRootRedirect("ROLE_USER", "/admin")).toBeNull();
    expect(adminRootRedirect("ROLE_STAFF", null)).toBeNull();
  });
});

describe("admin action wiring", () => {
  it("opens a confirmation before running booking actions", () => {
    const source = readFileSync(resolve(process.cwd(), "components", "admin-bookings.tsx"), "utf8");
    expect(source).toContain("AdminConfirmDialog");
    for (const kind of ["CASH", "CONFIRMED", "COMPLETED", "CANCELLED"]) {
      expect(source).toContain(`setPendingAction({ booking, kind: "${kind}" })`);
    }
    expect(source).toContain("runConfirmedAction");
  });

  it("opens a confirmation before deleting a rating", () => {
    const source = readFileSync(resolve(process.cwd(), "components", "admin-ratings.tsx"), "utf8");
    expect(source).toContain("AdminConfirmDialog");
    expect(source).toContain("onClick={() => setRatingToDelete(rating)}");
    expect(source).not.toContain("onClick={() => void remove(rating.id)}");
  });
});
