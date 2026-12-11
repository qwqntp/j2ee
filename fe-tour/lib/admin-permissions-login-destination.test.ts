import { describe, expect, it } from "vitest";
import { loginDestination } from "./admin-permissions";

describe("loginDestination open-redirect guard", () => {
  it("keeps same-origin relative paths for customers", () => {
    for (const next of [
      "/",
      "/tours",
      "/account/bookings/7",
      "/payment?tourId=3&guestCount=2",
      "/tours?q=ha-long&lang=vi",
      "/my-trips/12#details",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe(next);
      expect(loginDestination(null, next)).toBe(next);
      expect(loginDestination(undefined, next)).toBe(next);
    }
  });

  it("falls back to /tours for absolute, protocol-relative and scheme URLs", () => {
    for (const next of [
      "//evil.com/phish",
      "///evil.com/phish",
      "https://evil.com/phish",
      "http://evil.com/phish",
      "HTTPS://EVIL.COM",
      "javascript:alert(1)",
      "JaVaScRiPt:alert(1)",
      "data:text/html,<script>alert(1)</script>",
      "https:evil.com",
      "evil.com/phish",
      "tours",
      "",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe("/tours");
    }
    expect(loginDestination("ROLE_USER", null)).toBe("/tours");
  });

  it("falls back to /tours for backslash and encoded-separator tricks", () => {
    for (const next of [
      "\\evil.com\\phish",
      "/\\evil.com/phish",
      "/%2fevil.com/phish",
      "/%2Fevil.com/phish",
      "/%5cevil.com/phish",
      "/%5Cevil.com/phish",
      "/tours\\..\\admin",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe("/tours");
    }
  });

  it("falls back to /tours for control-character tricks", () => {
    for (const next of [
      "/\t/evil.com",
      "/\n/evil.com",
      "/\r/evil.com",
      "/tours\u0001",
      "\u0000/tours",
      " /tours",
      "\t//evil.com",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe("/tours");
    }
  });

  it("rejects bypasses that re-form a leading // after normalization or decoding", () => {
    for (const next of [
      "/..//evil.com",
      "/%2e%2e//evil.com",
      "/%2e%2e%2f%2fevil.com",
      "/./%2f%2fevil.com",
      "/%2E%2E%2F%2Fevil.com",
      "/.%2f/evil.com",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe("/tours");
    }
  });

  it("rejects encoded control characters and malformed percent-encoding", () => {
    for (const next of [
      "/%09/evil.com",
      "/%0a/evil.com",
      "/%0d/evil.com",
      "/%00/evil.com",
      "/%zz",
      "/tours/%",
      "/tours/%E0%A4%A",
    ]) {
      expect(loginDestination("ROLE_USER", next)).toBe("/tours");
    }
  });

  it("keeps console destinations for staff and admin regardless of next", () => {
    for (const next of ["/tours", "//evil.com/phish", "https://evil.com", "/\\evil.com", null]) {
      expect(loginDestination("ROLE_ADMIN", next)).toBe("/admin");
      expect(loginDestination("ROLE_STAFF", next)).toBe("/admin/bookings");
    }
  });
});
