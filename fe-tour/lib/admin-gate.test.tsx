import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { AdminGateContent, isFreshAdminValidation, useAdminAccess } from "../components/admin-gate";
import type { AuthSession } from "./types";

vi.mock("@/lib/admin-session", () => ({ getAdminRecheckAt: vi.fn() }));
vi.mock("@/lib/admin-permissions", async () => import("./admin-permissions"));
vi.mock("@/lib/auth", () => ({ ensureSession: vi.fn(), getStoredSession: vi.fn(), useSession: vi.fn() }));

const session = (roleName: string) => ({ accessToken: "fixture", account: { id: 7, roleName } }) as AuthSession;
function Child() { return <p>{useAdminAccess().account.roleName}</p>; }
function render(validated: AuthSession | null | undefined, stored = validated ?? null) {
  return renderToStaticMarkup(<AdminGateContent session={validated} stored={stored}
    getSession={async () => validated ?? null}><Child /></AdminGateContent>);
}

describe("admin area gate", () => {
  it("keeps checking and sign-in states without mounting protected content", () => {
    expect(render(undefined)).toContain("Checking admin access");
    expect(render(null)).toContain("Admin sign-in required");
  });
  it("allows validated staff and admin sessions", () => {
    expect(render(session("ROLE_STAFF"))).toBe("<p>ROLE_STAFF</p>");
    expect(render(session("ROLE_ADMIN"))).toBe("<p>ROLE_ADMIN</p>");
  });
  it("blocks customers and forged stored privilege labels", () => {
    expect(render(session("ROLE_USER"))).toContain("Workspace access required");
    expect(render(session("ROLE_USER"), session("ROLE_ADMIN"))).toContain("Workspace access required");
    expect(render(session("ROLE_STAFF"), session("ROLE_ADMIN"))).toContain("Workspace access required");
  });
});

describe("admin validation freshness", () => {
  const now = 1_800_000_000_000;
  const recheckAt = now + 60_000;
  const rotated = { ...session("ROLE_ADMIN"), csrfToken: "rotated" } as AuthSession;

  it("reuses validation for the same account across session object identities", () => {
    // ensureSession() rebuilds the stored session object on every validation
    // (fresh account payload, possibly rotated CSRF token), so identity
    // comparison can never hit the cache and every getSession() paid a /me call.
    expect(isFreshAdminValidation(session("ROLE_ADMIN"), rotated, recheckAt, now)).toBe(true);
  });

  it("does not reuse validation after an account switch", () => {
    const other = { accessToken: "", csrfToken: "rotated", account: { id: 8, roleName: "ROLE_ADMIN" } } as unknown as AuthSession;
    expect(isFreshAdminValidation(session("ROLE_ADMIN"), other, recheckAt, now)).toBe(false);
  });

  it("does not reuse validation at or past the recheck time", () => {
    expect(isFreshAdminValidation(session("ROLE_ADMIN"), rotated, recheckAt, recheckAt)).toBe(false);
  });

  it("does not reuse validation without a stored session", () => {
    expect(isFreshAdminValidation(session("ROLE_ADMIN"), null, recheckAt, now)).toBe(false);
  });
});
