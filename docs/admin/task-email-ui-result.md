# Hành Trình email UI overhaul

## Redesigned templates
- Added a shared, responsive, table-based HTML frame with inline styles, Outlook width handling, forest-green/sage/ivory colors, editorial serif headings, clear booking details, CTA and footer.
- Converted booking-created, payment-succeeded, booking-confirmed, cancellation, expiry, reschedule and departure-reminder messages to multipart HTML + plain text.
- Unified verification, password-reset and password-changed notifications on the same branded frame; verification also covers new-email verification without changing auth/token behavior.
- Business emails include booking reference, tour, departure dates, event status and booking/payment amounts when available. Amounts use grouped VND with no unnecessary decimals.
- Dynamic display values and links are HTML-escaped. Existing trusted frontend routes are used for verification/reset, booking details and account profile.

## Local previews
- Synthetic HTML previews: `tour/target/email-previews/`
- Includes seven business-event previews and verification, email-change verification, password-reset and password-changed previews.
- No real email delivery was performed.

## Tests
- `.\mvnw.cmd '-Dtest=EmailServiceTest,BusinessEmailTemplateTest' test`
- Result: 18 tests passed; 0 failures, 0 errors.
- Covers multipart/plain-text output, escaping, VND formatting, booking details, CTA links and synthetic preview generation.

## Limitations
- Browser rendering/screenshot inspection was unavailable after browser access was declined; previews were inspected as generated HTML.
- Email-change notification remains the existing email-verification flow; no separate old-address alert exists in the current delivery paths.
- No schema, API or frontend changes; RabbitMQ, outbox state/retries, authentication and token expiry remain unchanged. No refund functionality was restored or changed.
