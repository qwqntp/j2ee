import { describe, expect, it, vi } from "vitest";

const signOut = vi.fn();
vi.mock("./auth", () => ({ signOut }));

describe("admin sign out", () => {
  it.each([false, true])("returns to the storefront even if sign out fails: %s", async (fails) => {
    signOut.mockReset();
    if (fails) signOut.mockRejectedValue(new Error("offline"));
    else signOut.mockResolvedValue(undefined);
    const navigate = vi.fn();
    const { signOutAdmin } = await import("./admin-sign-out");

    await signOutAdmin(navigate);

    expect(signOut).toHaveBeenCalledOnce();
    expect(navigate).toHaveBeenCalledWith("/");
  });
});
