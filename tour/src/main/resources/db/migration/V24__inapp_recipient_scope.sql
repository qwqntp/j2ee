-- Existing unclassified rows are treated as operator-only unless ownership is provable.
ALTER TABLE inapp_notification_outbox ADD COLUMN recipient_scope VARCHAR(16) NOT NULL DEFAULT 'OPERATOR';
ALTER TABLE inapp_notifications ADD COLUMN recipient_scope VARCHAR(16) NOT NULL DEFAULT 'OPERATOR';

UPDATE inapp_notification_outbox o SET recipient_scope='OWNER'
WHERE o.resource_type='BOOKING'
  AND EXISTS (SELECT 1 FROM bookings b WHERE b.booking_id=o.resource_id AND b.account_id=o.recipient_id);
UPDATE inapp_notifications n SET recipient_scope='OWNER'
WHERE n.resource_type='BOOKING'
  AND EXISTS (SELECT 1 FROM bookings b WHERE b.booking_id=n.resource_id AND b.account_id=n.recipient_id);

ALTER TABLE inapp_notification_outbox ADD CONSTRAINT inapp_outbox_scope
    CHECK (recipient_scope IN ('OWNER','OPERATOR'));
ALTER TABLE inapp_notifications ADD CONSTRAINT inapp_notification_scope
    CHECK (recipient_scope IN ('OWNER','OPERATOR'));
