import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import { AuthForm } from "../components/auth-form";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), refresh: vi.fn() }),
  useSearchParams: () => new URLSearchParams("next=%2Faccount"),
}));
vi.mock("@/lib/api", () => ({
  ApiError: class ApiError extends Error {},
}));
vi.mock("@/lib/auth", () => ({ signIn: vi.fn(), signUp: vi.fn() }));
vi.mock("@/lib/flash", () => ({ publishFlash: vi.fn() }));
vi.mock("@/lib/admin-permissions", () => ({ loginDestination: vi.fn() }));
vi.mock("../components/google-signin-button", () => ({
  GoogleSignInButton: () => null,
}));

describe("auth form email-verification recovery", () => {
  it("links the login form to the verification page", () => {
    const html = renderToStaticMarkup(<AuthForm mode="login" />);

    expect(html).toContain('href="/verify-email"');
    expect(html).toContain("Resend verification email");
  });

  it("does not offer verification recovery while registering", () => {
    const html = renderToStaticMarkup(<AuthForm mode="register" />);

    expect(html).not.toContain('href="/verify-email"');
  });
});
