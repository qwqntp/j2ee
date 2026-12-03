import { describe, expect, it } from "vitest";
import { toastHostTarget } from "./toast-host";

describe("toast host placement", () => {
  it("uses the body when there is no open modal", () => {
    const body = {} as HTMLElement;
    const doc = { body, activeElement: null, querySelectorAll: () => [] } as unknown as Document;
    expect(toastHostTarget(doc)).toBe(body);
  });

  it("uses the focused modal when dialogs are nested", () => {
    const body = {} as HTMLElement;
    const parent = { contains: () => false };
    const child = { contains: () => true };
    const doc = { body, activeElement: {}, querySelectorAll: () => [parent, child] } as unknown as Document;
    expect(toastHostTarget(doc)).toBe(child);
  });

  it("falls back to the last modal if focus is not inside one", () => {
    const body = {} as HTMLElement;
    const first = { contains: () => false };
    const last = { contains: () => false };
    const doc = { body, activeElement: {}, querySelectorAll: () => [first, last] } as unknown as Document;
    expect(toastHostTarget(doc)).toBe(last);
  });
});
