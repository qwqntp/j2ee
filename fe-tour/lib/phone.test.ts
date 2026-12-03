import { describe, expect, it } from "vitest";
import { isValidOptionalPhone } from "./phone";

describe("optional phone validation", () => {
  it.each(["", "   ", "0901234567", "+84901234567", "+1 (202) 555-0123"])("accepts %s", (value) => {
    expect(isValidOptionalPhone(value)).toBe(true);
  });
  it.each(["123", "abc", "090abc1234", "+1202"])("rejects %s", (value) => {
    expect(isValidOptionalPhone(value)).toBe(false);
  });
});
