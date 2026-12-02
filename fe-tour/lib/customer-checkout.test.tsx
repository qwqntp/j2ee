import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { ReservationLink } from "../components/reservation-link";
import { CheckoutAccessContent } from "../components/checkout-access";
import { useSession } from "./auth";

vi.mock("@/lib/auth", () => ({ useSession: vi.fn() }));

describe("storefront reservation access", () => {
  for (const roleName of ["ROLE_ADMIN", "ROLE_STAFF"]) {
    it(`hides reservation actions for ${roleName}`, () => {
      vi.mocked(useSession).mockReturnValue({ account: { roleName } } as never);
      const html = renderToStaticMarkup(<ReservationLink href="/payment" label="Reserve" />);
      expect(html).not.toContain('href="/payment"');
      expect(html).toContain("Tour reservations are available to customer accounts only.");
    });
  }
  it("keeps the reservation link for customers and guests", () => {
    for (const session of [null, { account: { roleName: "ROLE_USER" } }]) {
      vi.mocked(useSession).mockReturnValue(session as never);
      expect(renderToStaticMarkup(<ReservationLink href="/payment" label="Reserve" />))
        .toContain('href="/payment"');
    }
  });
});

describe("checkout access", () => {
  it("blocks operational accounts without rendering checkout content", () => {
    for (const role of ["ROLE_ADMIN", "ROLE_STAFF"]) {
      const html = renderToStaticMarkup(<CheckoutAccessContent role={role}><p>checkout form</p></CheckoutAccessContent>);
      expect(html).toContain("Tour reservations are available to customer accounts only.");
      expect(html).not.toContain("checkout form");
    }
  });
  it("allows customer and guest checkout", () => {
    for (const role of ["ROLE_USER", null]) {
      expect(renderToStaticMarkup(<CheckoutAccessContent role={role}><p>checkout form</p></CheckoutAccessContent>))
        .toContain("checkout form");
    }
  });
});
