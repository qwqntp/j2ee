-- Accent-insensitive tour-name search: TourSearchRepositoryImpl calls unaccent()
-- on both the stored tour name and the keyword, so "Ha Long" finds "Hạ Long".
CREATE EXTENSION IF NOT EXISTS unaccent;
