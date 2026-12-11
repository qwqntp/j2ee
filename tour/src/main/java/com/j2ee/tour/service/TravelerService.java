package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.TravelerRequest;
import com.j2ee.tour.dto.response.TravelerResponse;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Traveler;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TravelerRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

@Service
public class TravelerService {
    private final TravelerRepository travelerRepository;
    private final BookingRepository bookingRepository;
    private final Clock clock;

    public TravelerService(TravelerRepository travelerRepository, BookingRepository bookingRepository,
                           Clock clock) {
        this.travelerRepository = travelerRepository;
        this.bookingRepository = bookingRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<TravelerResponse> list(Pageable pageable) {
        return PageResponse.from(travelerRepository.findAll(pageable), TravelerResponse::from);
    }

    @Transactional(readOnly = true)
    public TravelerResponse get(Long id) {
        return TravelerResponse.from(find(id));
    }

    @Transactional
    public TravelerResponse create(TravelerRequest request) {
        assertDateOfBirthNotFuture(request.dateOfBirth());
        Booking booking = bookingRepository.findByIdForUpdate(request.bookingId())
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
        List<Traveler> existing = travelerRepository.findByBookingBookingId(booking.getBookingId());
        if (existing.size() >= guestCount(booking)) {
            // Booking created without travelers carries placeholder rows: fill one instead of exceeding guestCount.
            Traveler placeholder = existing.stream()
                    .filter(traveler -> isPlaceholder(traveler, booking))
                    .findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                            "Booking already has the maximum number of travelers"));
            apply(placeholder, booking, request);
            return TravelerResponse.from(travelerRepository.save(placeholder));
        }
        Traveler traveler = new Traveler();
        apply(traveler, booking, request);
        return TravelerResponse.from(travelerRepository.save(traveler));
    }

    @Transactional
    public TravelerResponse update(Long id, TravelerRequest request) {
        assertDateOfBirthNotFuture(request.dateOfBirth());
        Traveler traveler = find(id);
        Booking booking = bookingRepository.findByIdForUpdate(request.bookingId())
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
        enforceGuestCount(booking, traveler.getTravelerId());
        apply(traveler, booking, request);
        return TravelerResponse.from(travelerRepository.save(traveler));
    }

    @Transactional
    public void delete(Long id) {
        travelerRepository.delete(find(id));
    }

    private void apply(Traveler traveler, Booking booking, TravelerRequest request) {
        traveler.setBooking(booking);
        traveler.setTravelerName(request.name());
        traveler.setTravelerDateOfBirth(request.dateOfBirth());
        traveler.setTravelerGender(request.gender());
        traveler.setTravelerIdDocument(request.idDocument());
        traveler.setTravelerPhone(request.phone());
        traveler.setTravelerEmail(request.email());
    }

    private void enforceGuestCount(Booking booking, Long excludeTravelerId) {
        long others = travelerRepository.findByBookingBookingId(booking.getBookingId()).stream()
                .filter(traveler -> !Objects.equals(traveler.getTravelerId(), excludeTravelerId))
                .count();
        if (others >= guestCount(booking)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Booking already has the maximum number of travelers");
        }
    }

    private int guestCount(Booking booking) {
        return booking.getBookingGuestCount() == null
                ? Integer.MAX_VALUE : booking.getBookingGuestCount();
    }

    private boolean isPlaceholder(Traveler traveler, Booking booking) {
        if (traveler.getTravelerDateOfBirth() != null || traveler.getTravelerGender() != null
                || traveler.getTravelerIdDocument() != null || traveler.getTravelerPhone() != null) {
            return false;
        }
        Account account = booking.getAccount();
        String placeholderName = account != null && account.getUsername() != null
                && !account.getUsername().isBlank() ? account.getUsername() : "Guest";
        return placeholderName.equals(traveler.getTravelerName());
    }

    private void assertDateOfBirthNotFuture(LocalDate dateOfBirth) {
        if (dateOfBirth != null && dateOfBirth.isAfter(LocalDate.now(clock))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Traveler date of birth cannot be in the future");
        }
    }

    private Traveler find(Long id) {
        return travelerRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Traveler not found"));
    }
}
