import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";
import { EmailChangeView } from "../components/email-change-view";

const actions = { onRequest: () => {}, onResend: () => {}, onCancel: () => {}, onProof: () => {} };

describe("email change presentation", () => {
  it("keeps the current address distinct from a pending address and offers its actions", () => {
    const html = renderToStaticMarkup(<EmailChangeView currentEmail="current@example.com"
      pendingEmail="pending@example.com" passwordSet googleLinked={false} busy={false} {...actions} />);
    expect(html).toContain("current@example.com");
    expect(html).toContain("pending@example.com");
    expect(html).toContain("Pending verification");
    expect(html).toContain("Resend link");
    expect(html).toContain("Cancel change");
    expect(html).toContain('autoComplete="current-password"');
  });

  it("does not ask Google-only accounts for a password", () => {
    const html = renderToStaticMarkup(<EmailChangeView currentEmail="current@example.com"
      pendingEmail={null} passwordSet={false} googleLinked busy={false} {...actions} />);
    expect(html).toContain("Send code");
    expect(html).toContain("Verification code");
    expect(html).toContain("New email address");
    expect(html).not.toContain('type="password"');
    expect(html).not.toContain("Cancel change");
  });

  it("prevents duplicate pending actions while a request is in flight", () => {
    const html = renderToStaticMarkup(<EmailChangeView currentEmail="current@example.com"
      pendingEmail="pending@example.com" passwordSet googleLinked={false} busy {...actions} />);
    expect(html.match(/disabled=""/g)?.length).toBeGreaterThanOrEqual(3);
  });
});
