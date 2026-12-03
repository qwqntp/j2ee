import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AccountProfile } from "./account-profile";
import type { Profile } from "@/lib/types";

const mocks = vi.hoisted(() => ({
  getProfile: vi.fn(),
  updateProfile: vi.fn(),
  changePassword: vi.fn(),
  ensureSession: vi.fn(),
  saveSession: vi.fn(),
  clearSession: vi.fn(),
  replace: vi.fn(),
  publishFlash: vi.fn(),
}));

vi.mock("next/navigation", () => {
  const router = { replace: mocks.replace };
  return { useRouter: () => router };
});
vi.mock("next/link", () => ({ default: ({ children, href }: { children: React.ReactNode; href: string }) => <a href={href}>{children}</a> }));
vi.mock("@/lib/api", () => ({
  ApiError: class ApiError extends Error { constructor(public status: number, message: string) { super(message); } },
  getProfile: mocks.getProfile,
  updateProfile: mocks.updateProfile,
  changePassword: mocks.changePassword,
}));
vi.mock("@/lib/auth", () => ({
  useSession: () => ({ account: { id: 1 } }),
  ensureSession: mocks.ensureSession,
  saveSession: mocks.saveSession,
  clearSession: mocks.clearSession,
}));
vi.mock("@/lib/flash", () => ({ publishFlash: mocks.publishFlash }));
vi.mock("@/lib/user-state", () => ({ registerUserRequest: () => () => {} }));

const profile: Profile = {
  customerId: 1, username: "lan", name: "Lan Nguyen", email: "lan@example.com",
  emailVerified: 1, phone: "123", address: "Hoi An", dateOfBirth: "1990-05-12",
  passwordSet: true, googleLinked: true,
};
const session = { accessToken: "", account: { id: 1 }, csrfToken: "fixture" };
let container: HTMLDivElement;
let root: Root;

function input(id: string): HTMLInputElement {
  return container.querySelector<HTMLInputElement>(`#${id}`)!;
}
function button(label: string): HTMLButtonElement {
  const result = [...container.querySelectorAll("button")].find((element) => element.textContent?.trim() === label);
  if (!result) throw new Error(`Missing button: ${label}`);
  return result;
}
async function click(label: string) {
  await act(async () => button(label).click());
}
async function change(id: string, value: string) {
  await act(async () => {
    const element = input(id);
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(element, value);
    element.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
async function submit(id: string) {
  await act(async () => input(id).closest("form")!.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true })));
}

beforeEach(async () => {
  vi.clearAllMocks();
  mocks.ensureSession.mockResolvedValue(session);
  mocks.getProfile.mockResolvedValue({ ...profile });
  container = document.createElement("div");
  document.body.appendChild(container);
  root = createRoot(container);
  await act(async () => { root.render(<AccountProfile />); });
});

afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
});

describe("account profile interactions", () => {
  it("preserves an unsaved edit across section navigation and displays actual connection status", async () => {
    expect(button("Save changes").disabled).toBe(true);
    await change("profile-name", "Lan Le");
    expect(button("Save changes").disabled).toBe(false);
    await click("Connected accounts");
    expect(button("Connected accounts").getAttribute("aria-current")).toBe("page");
    expect(container.textContent).toContain("Google sign-in is connected.");
    await click("Security");
    await click("Personal details");
    expect(input("profile-name").value).toBe("Lan Le");
    expect(button("Save changes").disabled).toBe(false);
  });

  it("validates and saves changed profile values, showing pending and success states", async () => {
    let finish!: (value: Profile) => void;
    mocks.updateProfile.mockReturnValue(new Promise<Profile>((resolve) => { finish = resolve; }));
    await change("profile-email", "invalid");
    await act(async () => input("profile-email").dispatchEvent(new FocusEvent("focusout", { bubbles: true })));
    expect(container.textContent).toContain("Email must be valid.");
    await submit("profile-name");
    expect(mocks.updateProfile).not.toHaveBeenCalled();
    await change("profile-email", "new@example.com");
    await submit("profile-name");
    expect(button("Saving…").disabled).toBe(true);
    expect(mocks.updateProfile).toHaveBeenCalledWith("", expect.objectContaining({ email: "new@example.com" }));
    await act(async () => finish({ ...profile, email: "new@example.com", emailVerified: 0 }));
    expect(container.textContent).toContain("verification link to the new email address");
    expect(button("Save changes").disabled).toBe(true);
    expect(container.textContent).toContain("Email not verified");
  });

  it("validates password confirmation, toggles visibility and saves the replacement session", async () => {
    await click("Security");
    await change("current-password", "old-password");
    await change("new-password", "new-password");
    await change("confirm-password", "mismatch");
    await act(async () => input("confirm-password").dispatchEvent(new FocusEvent("focusout", { bubbles: true })));
    expect(container.textContent).toContain("New passwords do not match.");
    await submit("current-password");
    expect(mocks.changePassword).not.toHaveBeenCalled();
    await act(async () => container.querySelector<HTMLButtonElement>('[aria-label="Show new password"]')!.click());
    expect(input("new-password").type).toBe("text");
    await change("confirm-password", "new-password");
    const replacement = { ...session, csrfToken: "replacement" };
    mocks.changePassword.mockResolvedValue(replacement);
    await submit("current-password");
    expect(mocks.changePassword).toHaveBeenCalledWith("", { currentPassword: "old-password", newPassword: "new-password" });
    expect(mocks.saveSession).toHaveBeenCalledWith(replacement);
    expect(input("current-password").value).toBe("");
    expect(container.textContent).toContain("Password changed. Your current session stays signed in.");
  });

  it("shows the password reset path for a Google-only account", async () => {
    await act(async () => root.unmount());
    mocks.getProfile.mockResolvedValue({ ...profile, passwordSet: false, googleLinked: false, emailVerified: 0 });
    root = createRoot(container);
    await act(async () => root.render(<AccountProfile />));
    await click("Security");
    expect(container.querySelector('a[href="/forgot-password"]')?.textContent).toContain("Set a password");
    await click("Connected accounts");
    expect(container.textContent).toContain("Google sign-in is not connected.");
    expect(container.textContent).toContain("Not verified");
  });

  it("keeps edits and displays an error when saving fails", async () => {
    mocks.updateProfile.mockRejectedValue(new Error("offline"));
    await change("profile-name", "Lan Le");
    await submit("profile-name");
    expect(container.querySelector('[role="alert"]')?.textContent).toContain("Could not save your profile");
    expect(input("profile-name").value).toBe("Lan Le");
    expect(button("Save changes").disabled).toBe(false);
  });

  it("keeps the user signed in and reports an incorrect current password", async () => {
    const { ApiError } = await import("@/lib/api");
    mocks.changePassword.mockRejectedValue(new ApiError(400, "Current password is incorrect"));
    await click("Security");
    await change("current-password", "wrong-password");
    await change("new-password", "new-password");
    await change("confirm-password", "new-password");
    await submit("current-password");
    expect(container.querySelector('[role="alert"]')?.textContent).toContain("Current password is incorrect");
    expect(mocks.clearSession).not.toHaveBeenCalled();
    expect(input("new-password").value).toBe("new-password");
  });
});
