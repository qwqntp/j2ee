ALTER TABLE inapp_notification_outbox
    ADD COLUMN reminder_reference_at TIMESTAMP;

ALTER TABLE business_email_outbox
    ADD COLUMN booking_id BIGINT REFERENCES bookings(booking_id) ON DELETE SET NULL,
    ADD COLUMN reminder_reference_at TIMESTAMP;

CREATE INDEX idx_business_email_reminder_booking
    ON business_email_outbox (booking_id, reminder_reference_at)
    WHERE event_type = 'DEPARTURE_REMINDER';

CREATE INDEX idx_booking_payment_reminder_candidates
    ON bookings (booking_created_at, booking_id)
    WHERE booking_status = 'PENDING' AND account_id IS NOT NULL;

CREATE INDEX idx_inapp_reminder_candidates
    ON inapp_notification_outbox (event_type, resource_id, reminder_reference_at)
    WHERE event_type IN ('PAYMENT_DEADLINE_REMINDER', 'DEPARTURE_REMINDER');
