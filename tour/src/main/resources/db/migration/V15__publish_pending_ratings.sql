-- Ratings are public as soon as they are submitted: there is no admin moderation step.
-- Legacy PENDING rows were submitted while moderation was enabled and would otherwise
-- stay invisible forever. REJECTED rows are left for an admin to delete.
UPDATE tour_ratings SET rating_status = 'APPROVED' WHERE rating_status = 'PENDING';
