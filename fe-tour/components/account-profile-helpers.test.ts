import { describe, expect, it } from "vitest";
import { hasProfileChanges, profileInitials } from "./account-profile-helpers";

describe("profile settings helpers", () => {
  it("detects changes without treating identical form values as edited", () => {
    const saved = { name: "Lan", email: "", phone: "", address: "", dateOfBirth: "" };
    expect(hasProfileChanges(saved, { ...saved })).toBe(false);
    expect(hasProfileChanges(saved, { ...saved, phone: "123" })).toBe(true);
    expect(hasProfileChanges(saved, { ...saved, name: "Lan " })).toBe(true);
  });

  it("uses up to two initials and falls back to the username", () => {
    expect(profileInitials("Lan Thi Nguyen", "lan")).toBe("LN");
    expect(profileInitials("", "lan")).toBe("L");
  });
});
