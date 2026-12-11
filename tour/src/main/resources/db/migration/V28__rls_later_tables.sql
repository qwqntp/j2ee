-- V28 - Supabase defence in depth: enable RLS on tables created after V12.
--
-- Same access model as V12: BACKEND ONLY. The backend connects as the schema-owner
-- role, so plain ENABLE keeps its normal access, while the Supabase Data API
-- (anon/authenticated) is denied because no permissive policy exists.
-- Additive only: no applied migration V1-V26 is edited.

ALTER TABLE public.audit_log ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.business_email_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.business_email_delivery ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.security_email_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.security_email_secrets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.security_email_delivery ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.inapp_notification_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.inapp_notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.support_policy_vectors ENABLE ROW LEVEL SECURITY;
