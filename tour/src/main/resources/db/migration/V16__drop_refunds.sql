-- V16: drop the refund feature.
-- The application no longer creates, reads or updates refund records: booking
-- cancellation is limited to PENDING bookings and the departure-cancel cascade
-- no longer reserves refunds. The table, its indexes and any policies are
-- removed with it. Applied-migration files are never edited.

DROP TABLE IF EXISTS public.refunds;
