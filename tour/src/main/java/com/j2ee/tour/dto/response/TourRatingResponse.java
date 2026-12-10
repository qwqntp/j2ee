package com.j2ee.tour.dto.response;

import com.j2ee.tour.model.TourRating;

import java.time.LocalDateTime;

/**
 * Public rating view. Owner and booking identifiers are deliberately omitted:
 * approved ratings are shown to everyone, so they must not disclose who rated
 * or which booking they came from. Moderation screens use AdminTourRatingResponse.
 */
public record TourRatingResponse(
        Long id,
        Long tourId,
        Integer rating,
        String comment,
        String status,
        LocalDateTime createdAt
) {
    public static TourRatingResponse from(TourRating rating) {
        return new TourRatingResponse(
                rating.getRatingId(),
                rating.getTour().getTourId(),
                rating.getRatingValue(),
                rating.getRatingComment(),
                rating.getRatingStatus(),
                rating.getRatingCreatedAt()
        );
    }
}
