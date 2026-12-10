package com.j2ee.tour.dto.response;

import com.j2ee.tour.model.TourRating;

import java.time.LocalDateTime;

/**
 * Admin-only rating view. Keeps the account and booking identifiers needed by
 * the moderation screen; never use this DTO on a public endpoint.
 */
public record AdminTourRatingResponse(
        Long id,
        Long tourId,
        Long accountId,
        String accountUsername,
        Long bookingId,
        Integer rating,
        String comment,
        String status,
        LocalDateTime createdAt
) {
    public static AdminTourRatingResponse from(TourRating rating) {
        return new AdminTourRatingResponse(
                rating.getRatingId(),
                rating.getTour().getTourId(),
                rating.getAccount().getAccountId(),
                rating.getAccount().getUsername(),
                rating.getBooking().getBookingId(),
                rating.getRatingValue(),
                rating.getRatingComment(),
                rating.getRatingStatus(),
                rating.getRatingCreatedAt()
        );
    }
}
