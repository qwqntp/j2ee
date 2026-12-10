package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TourRatingRequest;
import com.j2ee.tour.dto.response.AdminTourRatingResponse;
import com.j2ee.tour.dto.response.TourRatingPageResponse;
import com.j2ee.tour.dto.response.TourRatingResponse;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.TourRating;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourRatingRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
public class TourRatingService {

    private static final Set<String> ALLOWED_SORT_PROPERTIES = Set.of(
            "ratingCreatedAt", "ratingId", "ratingValue");
    private static final Set<String> ALLOWED_STATUSES = Set.of(
            "APPROVED", "REJECTED", "PENDING");

    private final TourRatingRepository ratingRepository;
    private final BookingRepository bookingRepository;
    private final TourRepository tourRepository;
    private final Clock clock;

    public TourRatingService(TourRatingRepository ratingRepository,
                             BookingRepository bookingRepository,
                             TourRepository tourRepository,
                             Clock clock) {
        this.ratingRepository = ratingRepository;
        this.bookingRepository = bookingRepository;
        this.tourRepository = tourRepository;
        this.clock = clock;
    }

    @Transactional
    public TourRatingResponse create(Long tourId, TourRatingRequest request,
                                     AuthPrincipal principal) {
        if (principal == null || principal.id() == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        tourRepository.findById(tourId)
                .orElseThrow(() -> new NoSuchElementException("Tour not found"));
        Booking booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));

        if (booking.getAccount() == null
                || !principal.id().equals(booking.getAccount().getAccountId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Booking not found");
        }
        if (!"COMPLETED".equals(booking.getBookingStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Only completed bookings can be rated");
        }
        if (booking.getDeparture() == null
                || booking.getDeparture().getTour() == null
                || !tourId.equals(booking.getDeparture().getTour().getTourId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Booking does not belong to this tour");
        }
        if (booking.getDeparture().getDepartureEndDate() == null
                || !booking.getDeparture().getDepartureEndDate().isBefore(LocalDateTime.now(clock))) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Only completed journeys can be rated");
        }
        if (ratingRepository.existsByBookingBookingId(booking.getBookingId())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Booking has already been rated");
        }

        TourRating rating = new TourRating();
        rating.setTour(booking.getDeparture().getTour());
        rating.setAccount(booking.getAccount());
        rating.setBooking(booking);
        rating.setRatingValue(request.rating());
        rating.setRatingComment(request.comment());
        rating.setRatingStatus("APPROVED");
        rating.setRatingCreatedAt(LocalDateTime.now(clock));
        return TourRatingResponse.from(ratingRepository.save(rating));
    }

    @Transactional(readOnly = true)
    public TourRatingPageResponse list(Long tourId, Pageable pageable) {
        requireAllowedSort(pageable);
        tourRepository.findById(tourId)
                .orElseThrow(() -> new NoSuchElementException("Tour not found"));

        Pageable effective = pageable.getSort().isSorted()
                ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "ratingCreatedAt")
                                .and(Sort.by(Sort.Direction.DESC, "ratingId")));
        Page<TourRating> page = ratingRepository.findByTourTourIdAndRatingStatus(
                tourId, "APPROVED", effective);
        Double averageValue = ratingRepository.averageRatingApproved(tourId);
        BigDecimal average = BigDecimal.valueOf(averageValue == null ? 0.0 : averageValue)
                .setScale(2, RoundingMode.HALF_UP);

        return new TourRatingPageResponse(
                page.getContent().stream().map(TourRatingResponse::from).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast(),
                page.hasNext(),
                page.hasPrevious(),
                average,
                page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTourRatingResponse> listAll(Pageable pageable) {
        return listAll(pageable, null, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminTourRatingResponse> listAll(Pageable pageable, String status, Long tourId) {
        requireAllowedSort(pageable);
        String normalized = normalizeStatus(status);
        Page<TourRating> page = tourId != null && normalized != null
                ? ratingRepository.findByTourTourIdAndRatingStatus(tourId, normalized, pageable)
                : tourId != null
                    ? ratingRepository.findByTourTourId(tourId, pageable)
                    : normalized != null
                        ? ratingRepository.findByRatingStatus(normalized, pageable)
                        : ratingRepository.findAll(pageable);
        return PageResponse.from(page, AdminTourRatingResponse::from);
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Unknown rating status: " + status.trim());
        }
        return normalized;
    }

    private void requireAllowedSort(Pageable pageable) {
        if (pageable == null || !pageable.getSort().isSorted()) {
            return;
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!ALLOWED_SORT_PROPERTIES.contains(order.getProperty())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Unsupported sort property: " + order.getProperty());
            }
        }
    }

    @Transactional
    public void delete(Long id) {
        ratingRepository.delete(ratingRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Rating not found")));
    }
}
