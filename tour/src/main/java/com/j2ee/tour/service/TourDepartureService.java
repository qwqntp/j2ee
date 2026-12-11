package com.j2ee.tour.service;

import org.springframework.beans.factory.annotation.Autowired;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TourDepartureRequest;
import com.j2ee.tour.dto.response.TourDepartureResponse;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TourGuide;
import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
public class TourDepartureService {
    private static final Set<String> CANCELLABLE_BOOKING_STATUSES =
            Set.of("PENDING", "PAID", "CONFIRMED");

    private final TourDepartureRepository departureRepository;
    private final TourRepository tourRepository;
    private final BookingRepository bookingRepository;
    private final InvoiceService invoiceService;
    // shortcut: optional setter keeps legacy constructors and their unit tests intact.
    private AuditLogService auditLogService;

    @Autowired(required = false)
    public void setAuditLogService(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    private BookingService bookingService;

    @Autowired(required = false)
    public void setBookingService(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    private void audit(String type, Long id, String action, Long actor, String details) {
        if (auditLogService != null) auditLogService.record(type, id, action, actor, details);
    }
    private final BusinessEmailOutbox outbox;
    private final GuideOverlapValidator overlapValidator;

    public TourDepartureService(TourDepartureRepository departureRepository,
                                TourRepository tourRepository,
                                BookingRepository bookingRepository,
                                BusinessEmailOutbox outbox,
                                GuideOverlapValidator overlapValidator,
                                InvoiceService invoiceService) {
        this.departureRepository = departureRepository;
        this.tourRepository = tourRepository;
        this.bookingRepository = bookingRepository;
        this.outbox = outbox;
        this.overlapValidator = overlapValidator;
        this.invoiceService = invoiceService;
    }

    @Transactional(readOnly = true)
    public PageResponse<TourDepartureResponse> list(Pageable pageable) {
        return PageResponse.from(departureRepository.findAll(pageable), TourDepartureResponse::from);
    }

    @Transactional(readOnly = true)
    public TourDepartureResponse get(Long id) {
        return TourDepartureResponse.from(find(id));
    }

    @Transactional
    public TourDepartureResponse create(TourDepartureRequest request) {
        TourDeparture departure = new TourDeparture();
        departure.setDepartureCreatedAt(LocalDateTime.now());
        apply(departure, request, 0, null, null);
        return TourDepartureResponse.from(departureRepository.save(departure));
    }

    @Transactional
    public TourDepartureResponse update(Long id, TourDepartureRequest request) {
        TourDeparture departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Tour departure not found"));
        String previousStatus = departure.getDepartureStatus();
        LocalDateTime previousStart = departure.getDepartureStartDate();
        LocalDateTime previousEnd = departure.getDepartureEndDate();
        apply(departure, request, departure.getDepartureBookedSlots(), previousStart, previousEnd);
        TourDeparture saved = departureRepository.save(departure);
        if (!"CANCELLED".equals(previousStatus) && "CANCELLED".equals(saved.getDepartureStatus())) {
            cascadeCancel(saved);
        } else if (!"CANCELLED".equals(saved.getDepartureStatus())
                && (!java.util.Objects.equals(previousStart, saved.getDepartureStartDate())
                || !java.util.Objects.equals(previousEnd, saved.getDepartureEndDate()))) {
            for (Long bookingId : bookingRepository.findBookingIdsByDepartureId(id)) {
                bookingRepository.findById(bookingId)
                        .filter(booking -> CANCELLABLE_BOOKING_STATUSES.contains(booking.getBookingStatus()))
                        .ifPresent(outbox::enqueueRescheduled);
            }
        }
        audit("DEPARTURE", id, "DEPARTURE_UPDATE", null, request.status());
        return TourDepartureResponse.from(saved);
    }

    /**
     * Cancelling a departure cancels its live bookings and frees the seats.
     * Completed trips and already-cancelled bookings are kept.
     */
    private void cascadeCancel(TourDeparture departure) {
        for (Long bookingId : bookingRepository.findBookingIdsByDepartureId(departure.getDepartureId())) {
            // Read after locking so a concurrent payment settlement that wins the lock is visible here.
            Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
            if (booking == null || !CANCELLABLE_BOOKING_STATUSES.contains(booking.getBookingStatus())) {
                continue;
            }
            booking.setBookingStatus("CANCELLED");
            bookingRepository.save(booking);
            // Same transaction as the cancellation: a paid invoice must
            // not keep showing PAID after the booking was cancelled. No-op when
            // the booking never had an invoice.
            invoiceService.voidForBooking(booking.getBookingId());
            if (bookingService != null) bookingService.releasePromotionUsage(booking);
            outbox.enqueue(booking, "BOOKING_CANCELLED");
        }
        departure.setDepartureBookedSlots(0);
        departureRepository.save(departure);
    }

    @Transactional
    public void delete(Long id) {
        TourDeparture departure = departureRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Tour departure not found"));
        if (bookingRepository.existsByDepartureDepartureId(id)) {
            throw new IllegalStateException("Cannot delete a departure that still has bookings");
        }
        departureRepository.delete(departure);
    }

    private void apply(TourDeparture departure, TourDepartureRequest request, int currentBookedSlots,
                       LocalDateTime previousStart, LocalDateTime previousEnd) {
        if (!request.endDate().isAfter(request.startDate())) {
            throw new IllegalStateException("Departure end date must be after start date");
        }
        assertDepartureDatesNotInPast(request, previousStart, previousEnd);
        String status = request.status() == null ? "OPEN" : request.status();
        // bookedSlots is server-owned: derived from live bookings, never trusted from the client.
        int bookedSlots = resolveBookedSlots(departure, request, currentBookedSlots, status);
        if (bookedSlots > request.capacity()) {
            throw new IllegalStateException("Booked slots cannot exceed capacity");
        }

        Tour tour = tourRepository.findById(request.tourId())
                .orElseThrow(() -> new NoSuchElementException("Tour not found"));
        if (bookedSlots == request.capacity() && "OPEN".equals(status)) {
            status = "FULL";
        }
        if (bookedSlots < request.capacity() && "FULL".equals(status)) {
            throw new IllegalStateException("A departure with available seats cannot be FULL");
        }

        TourGuide guide = tour.getTourGuide();
        if (guide != null && !"CANCELLED".equals(status)) {
            overlapValidator.assertGuideAvailable(guide.getTourGuideId(),
                    request.startDate(), request.endDate(), departure.getDepartureId());
        }

        departure.setTour(tour);
        departure.setDepartureStartDate(request.startDate());
        departure.setDepartureEndDate(request.endDate());
        departure.setDepartureCapacity(request.capacity());
        departure.setDepartureBookedSlots(bookedSlots);
        departure.setDeparturePrice(request.price());
        departure.setDepartureMeetingPoint(request.meetingPoint());
        departure.setDepartureStatus(status);
    }

    private void assertDepartureDatesNotInPast(TourDepartureRequest request,
                                               LocalDateTime previousStart, LocalDateTime previousEnd) {
        boolean datesUnchanged = previousStart != null && previousEnd != null
                && request.startDate().equals(previousStart) && request.endDate().equals(previousEnd);
        if (datesUnchanged) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (!request.startDate().isAfter(now) || !request.endDate().isAfter(now)) {
            throw new IllegalStateException("Departure start and end dates must be in the future");
        }
    }

    private int resolveBookedSlots(TourDeparture departure, TourDepartureRequest request,
                                   int currentBookedSlots, String targetStatus) {
        if (departure.getDepartureId() == null) {
            if (request.bookedSlots() != null && request.bookedSlots() != 0) {
                throw new IllegalStateException(
                        "Booked slots are derived from bookings and cannot be set for a new departure");
            }
            return 0;
        }
        if ("CANCELLED".equals(targetStatus)) {
            return 0;
        }
        int liveBookedSlots = liveBookedSlots(departure.getDepartureId());
        Integer requested = request.bookedSlots();
        if (requested != null && requested != liveBookedSlots) {
            // An echoed stored value below live is repaired upward; any other mismatch is rejected.
            boolean echoedBelowLive = requested == currentBookedSlots && requested < liveBookedSlots;
            if (!echoedBelowLive) {
                throw new IllegalStateException("Booked slots must match active bookings ("
                        + liveBookedSlots + "), not " + requested);
            }
        }
        return liveBookedSlots;
    }

    private int liveBookedSlots(Long departureId) {
        int live = 0;
        for (Long bookingId : bookingRepository.findBookingIdsByDepartureId(departureId)) {
            Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
            if (booking != null && !"CANCELLED".equals(booking.getBookingStatus())
                    && booking.getBookingGuestCount() != null) {
                live += booking.getBookingGuestCount();
            }
        }
        return live;
    }

    private TourDeparture find(Long id) {
        return departureRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Tour departure not found"));
    }
}
