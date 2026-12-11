package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.AdminBookingFilter;
import com.j2ee.tour.dto.request.BookingTravelerRequest;
import com.j2ee.tour.dto.request.BookingUpdateRequest;
import com.j2ee.tour.dto.request.CreateBookingRequest;
import com.j2ee.tour.dto.response.BookingResponse;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Promotion;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.Traveler;
import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.BookingSpecifications;
import com.j2ee.tour.repository.InvoiceRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.PromotionRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TravelerRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class BookingService {
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String ADMIN_ROLE = "ROLE_ADMIN";
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final String REFUND_REMOVED_CANCEL_MESSAGE =
            "Refund support was removed; paid and confirmed bookings cannot be cancelled";

    private final BookingRepository bookingRepository;
    private final TourDepartureRepository departureRepository;
    private final AccountRepository accountRepository;
    private final PromotionRepository promotionRepository;
    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceService invoiceService;
    private final TravelerRepository travelerRepository;
    private final BusinessEmailOutbox outbox;
    private final Clock clock;
    private final boolean requireEmailVerification;
    private final int maxGuests;
    private final int cutoffHours;

    public BookingService(BookingRepository bookingRepository,
                          TourDepartureRepository departureRepository,
                          AccountRepository accountRepository,
                          PromotionRepository promotionRepository,
                          PaymentRepository paymentRepository,
                          InvoiceRepository invoiceRepository,
                          InvoiceService invoiceService,
                          TravelerRepository travelerRepository,
                          BusinessEmailOutbox outbox,
                          Clock clock,
                          @Value("${app.auth.require-email-verification:true}")
                          boolean requireEmailVerification,
                          @Value("${app.booking.max-guests:20}")
                          int maxGuests,
                          @Value("${app.booking.cutoff-hours:24}")
                          int cutoffHours) {
        this.bookingRepository = bookingRepository;
        this.departureRepository = departureRepository;
        this.accountRepository = accountRepository;
        this.promotionRepository = promotionRepository;
        this.paymentRepository = paymentRepository;
        this.invoiceRepository = invoiceRepository;
        this.invoiceService = invoiceService;
        this.travelerRepository = travelerRepository;
        this.outbox = outbox;
        this.clock = clock;
        this.requireEmailVerification = requireEmailVerification;
        this.maxGuests = maxGuests;
        this.cutoffHours = cutoffHours;
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> list(Pageable pageable, AuthPrincipal principal) {
        return list(pageable, principal, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> list(Pageable pageable, AuthPrincipal principal,
                                              AdminBookingFilter filter) {
        Pageable effective = pageable.getSort().isSorted()
                ? pageable
                : PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                        Sort.by(Sort.Direction.DESC, "bookingCreatedAt")
                                .and(Sort.by(Sort.Direction.DESC, "bookingId")));
        Page<Booking> bookings;
        if (filter == null) {
            bookings = (isAdmin(principal) || isStaff(principal))
                    ? bookingRepository.findAll(effective)
                    : bookingRepository.findByAccountAccountId(principal.id(), effective);
        } else {
            Specification<Booking> spec = BookingSpecifications.from(filter);
            if (!isAdmin(principal) && !isStaff(principal)) {
                spec = spec.and(BookingSpecifications.ownedBy(principal.id()));
            }
            bookings = bookingRepository.findAll(spec, effective);
        }
        return PageResponse.from(bookings, BookingResponse::from);
    }

    @Transactional(readOnly = true)
    public BookingResponse get(Long id, AuthPrincipal principal) {
        if (isStaff(principal)) {
            return BookingResponse.from(find(id));
        }
        return BookingResponse.from(findOwned(id, principal));
    }

    @Transactional(readOnly = true)
    public BookingResponse getByCode(String bookingCode, AuthPrincipal principal) {
        Booking booking = bookingRepository.findByBookingCode(bookingCode)
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
        if (!isStaff(principal)) {
            ensureOwner(booking, principal);
        }
        return BookingResponse.from(booking);
    }

    @Transactional
    public BookingResponse create(CreateBookingRequest request, AuthPrincipal principal) {
        if ((!isAdmin(principal) && !"ROLE_USER".equals(principal.role()))
                || (isAdmin(principal)
                    && (request.accountId() == null || request.accountId().equals(principal.id())))) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Tour reservations are available to customer accounts only.");
        }
        List<BookingTravelerRequest> travelerRequests = request.travelers();
        if (travelerRequests != null && !travelerRequests.isEmpty()
                && travelerRequests.size() != request.guestCount()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Traveler list size must match guestCount");
        }
        if (travelerRequests != null) {
            travelerRequests.forEach(traveler -> assertDateOfBirthNotFuture(traveler.dateOfBirth()));
        }
        if (request.guestCount() > maxGuests) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Guest count cannot exceed " + maxGuests);
        }
        if (request.accountId() != null && !isAdmin(principal)) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Only administrators can create a booking for another account");
        }

        if (!isAdmin(principal) && requireEmailVerification && !isEmailVerified(principal)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Email not verified");
        }

        Long ownerId = isAdmin(principal)
                ? request.accountId()
                : principal.id();
        Account account = ownerId == null ? null : accountRepository.findById(ownerId)
                .orElseThrow(() -> new NoSuchElementException("Account not found"));

        TourDeparture departure = departureRepository.findByIdForUpdate(request.departureId())
                .orElseThrow(() -> new NoSuchElementException("Departure not found"));

        if (!"OPEN".equals(departure.getDepartureStatus())) {
            throw new IllegalStateException("Departure is not open for booking");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!departure.getDepartureStartDate().isAfter(now)) {
            throw new IllegalStateException("Departure has already started");
        }
        if (!departure.getDepartureStartDate().isAfter(now.plusHours(cutoffHours))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Bookings must be made at least " + cutoffHours + " hours before departure");
        }
        reserveSeats(departure, request.guestCount());

        BigDecimal subtotal = departure.getDeparturePrice()
                .multiply(BigDecimal.valueOf(request.guestCount()));

        Promotion promotion = null;
        BigDecimal discount = BigDecimal.ZERO;
        if (request.promotionCode() != null && !request.promotionCode().isBlank()) {
            promotion = findValidPromotion(request.promotionCode(), subtotal);
            discount = calculateDiscount(promotion, subtotal);
            int usedCount = promotion.getPromotionUsedCount() == null
                    ? 0
                    : promotion.getPromotionUsedCount();
            promotion.setPromotionUsedCount(usedCount + 1);
            promotionRepository.save(promotion);
        }

        BigDecimal total = subtotal.subtract(discount);
        if (total.signum() < 0) {
            total = BigDecimal.ZERO;
        }

        Booking booking = new Booking();
        booking.setBookingCode("BK-" + LocalDateTime.now(clock).format(CODE_DATE) + "-"
                + UUID.randomUUID().toString().substring(0, 4));
        booking.setBookingCreatedAt(LocalDateTime.now(clock));
        booking.setBookingGuestCount(request.guestCount());
        booking.setBookingUnitPrice(departure.getDeparturePrice());
        booking.setBookingSubtotal(subtotal);
        booking.setBookingDiscountAmount(discount);
        booking.setBookingTotalAmount(total);
        // Zero-total (100% promo) bookings have nothing to pay: settle immediately.
        booking.setBookingStatus(total.signum() == 0 ? "PAID" : "PENDING");
        booking.setBookingNote(request.note());
        booking.setDeparture(departure);
        booking.setAccount(account);
        booking.setPromotion(promotion);

        Booking saved = bookingRepository.save(booking);
        if (travelerRequests != null && !travelerRequests.isEmpty()) {
            List<Traveler> travelers = travelerRequests.stream()
                    .map(travelerRequest -> toTraveler(saved, travelerRequest))
                    .toList();
            saved.getTravelers().addAll(travelerRepository.saveAll(travelers));
        } else {
            List<Traveler> travelers = new ArrayList<>();
            for (int i = 0; i < request.guestCount(); i++) {
                travelers.add(placeholderTraveler(saved));
            }
            saved.getTravelers().addAll(travelerRepository.saveAll(travelers));
        }
        if (total.signum() == 0) {
            invoiceService.createForPaidBooking(saved);
        }
        sendBookingConfirmation(saved);
        if (total.signum() == 0) {
            outbox.enqueue(saved, "PAYMENT_SUCCEEDED");
        }
        return BookingResponse.from(saved);
    }

    @Transactional
    public BookingResponse update(Long id, BookingUpdateRequest request, AuthPrincipal principal) {
        Booking booking = findOwnedForUpdate(id, principal);
        if (!isAdmin(principal) && (request.accountId() != null || request.status() != null)) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Only administrators can change the booking owner or status");
        }
        int oldGuestCount = booking.getBookingGuestCount();
        String oldStatus = booking.getBookingStatus();
        if (request.guestCount() != null && request.guestCount() != oldGuestCount) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Guest count cannot be changed; cancel and rebook instead");
        }
        if ("CANCELLED".equals(request.status())
                && ("PAID".equals(oldStatus) || "CONFIRMED".equals(oldStatus))) {
            throw new ApiException(HttpStatus.CONFLICT, REFUND_REMOVED_CANCEL_MESSAGE);
        }
        BookingStateMachine.assertTransition(oldStatus,
                request.status() == null ? oldStatus : request.status());
        if ("COMPLETED".equals(request.status()) && !"COMPLETED".equals(oldStatus)) {
            assertTripFinished(booking);
        }
        if (request.accountId() != null || request.status() != null || request.guestCount() != null) {
            VnpayPaymentService.requireNoUnresolvedAttempt(paymentRepository, id);
        }
        boolean seatsMayChange = request.guestCount() != null || request.status() != null;
        TourDeparture departure = seatsMayChange
                ? departureRepository.findByIdForUpdate(booking.getDeparture().getDepartureId())
                .orElseThrow(() -> new NoSuchElementException("Departure not found"))
                : booking.getDeparture();

        int newGuestCount = request.guestCount() == null ? oldGuestCount : request.guestCount();
        String newStatus = request.status() == null ? oldStatus : request.status();

        // A PENDING booking that already collected successful payments cannot be cancelled
        // now that refund support was removed; a generic status PUT must never release seats
        // or mutate the booking for such a cancellation.
        if ("CANCELLED".equals(newStatus) && !"CANCELLED".equals(oldStatus)) {
            BigDecimal paid = paymentRepository.sumSuccessfulPayments(id);
            if (paid != null && paid.compareTo(BigDecimal.ZERO) > 0) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Partially paid bookings cannot be cancelled because refund support was removed");
            }
        }

        BigDecimal newSubtotal = null;
        BigDecimal newDiscount = null;
        if (request.guestCount() != null) {
            newSubtotal = departure.getDeparturePrice()
                    .multiply(BigDecimal.valueOf(newGuestCount));
            newDiscount = booking.getBookingDiscountAmount() == null
                    ? BigDecimal.ZERO
                    : booking.getBookingDiscountAmount();
            Promotion promotion = booking.getPromotion();
            if (promotion != null) {
                if (promotion.getPromotionMinOrderAmount() != null
                        && newSubtotal.compareTo(promotion.getPromotionMinOrderAmount()) < 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST,
                            "Order does not meet promotion minimum amount");
                }
                newDiscount = calculateDiscount(promotion, newSubtotal);
            }
        }

        int oldReserved = "CANCELLED".equals(oldStatus) ? 0 : oldGuestCount;
        int newReserved = "CANCELLED".equals(newStatus) ? 0 : newGuestCount;
        int delta = newReserved - oldReserved;
        if (delta > 0) {
            reserveSeats(departure, delta);
        } else if (delta < 0) {
            releaseSeats(departure, -delta);
        }

        if (request.accountId() != null) {
            Account account = accountRepository.findById(request.accountId())
                    .orElseThrow(() -> new NoSuchElementException("Account not found"));
            booking.setAccount(account);
        }
        if (request.guestCount() != null) {
            booking.setBookingUnitPrice(departure.getDeparturePrice());
            booking.setBookingSubtotal(newSubtotal);
            booking.setBookingDiscountAmount(newDiscount);
            BigDecimal total = newSubtotal.subtract(newDiscount);
            if (total.signum() < 0) {
                total = BigDecimal.ZERO;
            }
            booking.setBookingTotalAmount(total);
        }
        if ("PAID".equals(newStatus)
                && paymentRepository.sumSuccessfulPayments(id)
                .compareTo(booking.getBookingTotalAmount()) < 0) {
            throw new IllegalStateException("Booking can only be PAID when successful payments cover the total");
        }
        if (!"CANCELLED".equals(oldStatus) && "CANCELLED".equals(newStatus)) {
            releasePromotionUsage(booking);
        }

        booking.setBookingGuestCount(newGuestCount);
        booking.setBookingStatus(newStatus);
        if (request.note() != null) {
            booking.setBookingNote(request.note());
        }
        Booking saved = bookingRepository.save(booking);
        if (!"PAID".equals(oldStatus) && "PAID".equals(newStatus)) {
            invoiceService.createForPaidBooking(saved);
            outbox.enqueue(saved, "PAYMENT_SUCCEEDED");
        }
        if (!"CONFIRMED".equals(oldStatus) && "CONFIRMED".equals(newStatus)) {
            outbox.enqueue(saved, "BOOKING_CONFIRMED");
        }
        if (!"CANCELLED".equals(oldStatus) && "CANCELLED".equals(newStatus)) {
            sendBookingCancellation(saved);
        }
        return BookingResponse.from(saved);
    }

    /**
     * Owner (or admin) confirms a PAID booking, signalling the seats are secured
     * and the trip is accepted. Part of the PENDING -> PAID -> CONFIRMED ->
     * COMPLETED lifecycle.
     */
    @Transactional
    public BookingResponse confirm(Long id, AuthPrincipal principal) {
        Booking booking = findOwnedForUpdate(id, principal, true);
        // Legacy zero-total bookings stayed PENDING (nothing to pay); settle them here.
        if ("PENDING".equals(booking.getBookingStatus()) && isZeroTotal(booking)) {
            booking.setBookingStatus("PAID");
            Booking saved = bookingRepository.save(booking);
            invoiceService.createForPaidBooking(saved);
            outbox.enqueue(saved, "PAYMENT_SUCCEEDED");
        }
        if (!"PAID".equals(booking.getBookingStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Only paid bookings can be confirmed");
        }
        booking.setBookingStatus("CONFIRMED");
        Booking saved = bookingRepository.save(booking);
        outbox.enqueue(saved, "BOOKING_CONFIRMED");
        return BookingResponse.from(saved);
    }

    /**
     * Owner (or admin) marks a CONFIRMED booking COMPLETED after the trip.
     */
    @Transactional
    public BookingResponse complete(Long id, AuthPrincipal principal) {
        Booking booking = findOwnedForUpdate(id, principal, true);
        if (!"CONFIRMED".equals(booking.getBookingStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Only confirmed bookings can be completed");
        }
        assertTripFinished(booking);
        booking.setBookingStatus("COMPLETED");
        return BookingResponse.from(bookingRepository.save(booking));
    }

    @Transactional
    public BookingResponse cancel(Long id, AuthPrincipal principal) {
        Booking booking = findOwnedForUpdate(id, principal, true);
        String status = booking.getBookingStatus();
        if ("PAID".equals(status) || "CONFIRMED".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, REFUND_REMOVED_CANCEL_MESSAGE);
        }
        if (isStaff(principal) && !"PENDING".equals(status)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Staff can only cancel pending unpaid bookings");
        }
        if (!"PENDING".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Only pending unpaid bookings can be cancelled");
        }
        VnpayPaymentService.requireNoUnresolvedAttempt(paymentRepository, id);
        BigDecimal paid = paymentRepository.sumSuccessfulPayments(id);
        if (paid != null && paid.compareTo(BigDecimal.ZERO) > 0) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Only pending unpaid bookings can be cancelled");
        }

        return cancelPendingBooking(booking, "BOOKING_CANCELLED");
    }

    @Transactional
    public boolean expirePending(Long id, LocalDateTime cutoff) {
        Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
        if (booking == null || !"PENDING".equals(booking.getBookingStatus())
                || booking.getBookingCreatedAt() == null
                || !booking.getBookingCreatedAt().isBefore(cutoff)) {
            return false;
        }
        if (paymentRepository.existsByBookingBookingIdAndPaymentStatus(id, "SUCCESS")
                || VnpayPaymentService.managedAttempts(paymentRepository, id).stream()
                .anyMatch(payment -> "PENDING".equals(payment.getPaymentStatus()))) {
            return false;
        }
        cancelPendingBooking(booking, "BOOKING_EXPIRED");
        return true;
    }

    private BookingResponse cancelPendingBooking(Booking booking, String eventType) {
        TourDeparture departure = departureRepository
                .findByIdForUpdate(booking.getDeparture().getDepartureId())
                .orElseThrow(() -> new NoSuchElementException("Departure not found"));
        releaseSeats(departure, booking.getBookingGuestCount());
        releasePromotionUsage(booking);
        booking.setBookingStatus("CANCELLED");
        Booking saved = bookingRepository.save(booking);
        outbox.enqueue(saved, eventType);
        return BookingResponse.from(saved);
    }

    @Transactional
    public void delete(Long id, AuthPrincipal principal) {
        Booking booking = findOwnedForUpdate(id, principal);
        if (paymentRepository.existsByBookingBookingId(id)) {
            throw new IllegalStateException("Cannot delete a booking that has payments");
        }
        if (invoiceRepository.existsByBookingBookingId(id)) {
            throw new IllegalStateException("Cannot delete a booking that has an invoice");
        }

        TourDeparture departure = departureRepository.findByIdForUpdate(booking.getDeparture().getDepartureId())
                .orElseThrow(() -> new NoSuchElementException("Departure not found"));
        if (!"CANCELLED".equals(booking.getBookingStatus())) {
            releaseSeats(departure, booking.getBookingGuestCount());
            // Cancel already released usage; release here exactly once for live bookings.
            releasePromotionUsage(booking);
        }
        travelerRepository.deleteAll(booking.getTravelers());
        bookingRepository.delete(booking);
    }

    private void sendBookingConfirmation(Booking booking) {
        outbox.enqueue(booking, "BOOKING_CREATED");
    }

    private void sendBookingCancellation(Booking booking) {
        outbox.enqueue(booking, "BOOKING_CANCELLED");
    }

    private Traveler toTraveler(Booking booking, BookingTravelerRequest request) {
        Traveler traveler = new Traveler();
        traveler.setBooking(booking);
        traveler.setTravelerName(request.fullName());
        traveler.setTravelerDateOfBirth(request.dateOfBirth());
        traveler.setTravelerGender(request.gender());
        traveler.setTravelerIdDocument(request.idDocument());
        traveler.setTravelerPhone(request.phone());
        traveler.setTravelerEmail(request.email());
        return traveler;
    }

    private Traveler placeholderTraveler(Booking booking) {
        Traveler traveler = new Traveler();
        traveler.setBooking(booking);
        Account account = booking.getAccount();
        traveler.setTravelerName(account != null && account.getUsername() != null
                && !account.getUsername().isBlank() ? account.getUsername() : "Guest");
        if (account != null) {
            traveler.setTravelerEmail(account.getAccountEmail());
        }
        return traveler;
    }

    private void assertDateOfBirthNotFuture(LocalDate dateOfBirth) {
        if (dateOfBirth != null && dateOfBirth.isAfter(LocalDate.now(clock))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Traveler date of birth cannot be in the future");
        }
    }

    private void assertTripFinished(Booking booking) {
        LocalDateTime tripEnd = booking.getDeparture() == null
                ? null : booking.getDeparture().getDepartureEndDate();
        if (tripEnd == null || LocalDateTime.now(clock).isBefore(tripEnd)) {
            throw new ApiException(HttpStatus.CONFLICT, "Trip has not finished yet");
        }
    }

    private boolean isZeroTotal(Booking booking) {
        return booking.getBookingTotalAmount() != null
                && booking.getBookingTotalAmount().signum() == 0;
    }

    private Promotion findValidPromotion(String rawCode, BigDecimal subtotal) {
        String code = rawCode.trim();
        Promotion promotion = promotionRepository.findByPromotionCodeIgnoreCaseForUpdate(code)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "Promotion code is invalid"));
        if (!Boolean.TRUE.equals(promotion.getPromotionActive())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Promotion is not active");
        }
        LocalDate today = LocalDate.now(clock);
        if (today.isBefore(promotion.getStartDate()) || today.isAfter(promotion.getEndDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Promotion is not valid today");
        }
        int usedCount = promotion.getPromotionUsedCount() == null
                ? 0
                : promotion.getPromotionUsedCount();
        if (promotion.getPromotionUsageLimit() != null
                && usedCount >= promotion.getPromotionUsageLimit()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Promotion usage limit reached");
        }
        if (promotion.getPromotionMinOrderAmount() != null
                && subtotal.compareTo(promotion.getPromotionMinOrderAmount()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Order does not meet promotion minimum amount");
        }
        return promotion;
    }

    private BigDecimal calculateDiscount(Promotion promotion, BigDecimal subtotal) {
        BigDecimal discount = subtotal.multiply(promotion.getDiscountPercentage())
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return discount.compareTo(subtotal) > 0 ? subtotal : discount;
    }

    public void releasePromotionUsage(Booking booking) {
        Promotion promotion = booking.getPromotion();
        if (promotion == null || promotion.getPromotionId() == null) {
            return;
        }
        Promotion locked = promotionRepository.findByIdForUpdate(promotion.getPromotionId())
                .orElse(promotion);
        int usedCount = locked.getPromotionUsedCount() == null
                ? 0
                : locked.getPromotionUsedCount();
        if (usedCount > 0) {
            locked.setPromotionUsedCount(usedCount - 1);
            promotionRepository.save(locked);
        }
    }

    private void reserveSeats(TourDeparture departure, int seats) {
        if (seats > departure.getSeatsAvailable()) {
            throw new IllegalStateException("Not enough seats available");
        }
        departure.setDepartureBookedSlots(departure.getDepartureBookedSlots() + seats);
        syncDepartureStatus(departure);
        departureRepository.save(departure);
    }

    private void releaseSeats(TourDeparture departure, int seats) {
        int released = Math.min(seats, departure.getDepartureBookedSlots());
        departure.setDepartureBookedSlots(departure.getDepartureBookedSlots() - released);
        syncDepartureStatus(departure);
        departureRepository.save(departure);
    }

    private void syncDepartureStatus(TourDeparture departure) {
        if (departure.getDepartureBookedSlots() >= departure.getDepartureCapacity()) {
            if (!"CANCELLED".equals(departure.getDepartureStatus())
                    && !"CLOSED".equals(departure.getDepartureStatus())) {
                departure.setDepartureStatus("FULL");
            }
        } else if ("FULL".equals(departure.getDepartureStatus())) {
            departure.setDepartureStatus("OPEN");
        }
    }

    private Booking find(Long id) {
        return bookingRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
    }

    private Booking findOwned(Long id, AuthPrincipal principal) {
        Booking booking = find(id);
        ensureOwner(booking, principal);
        return booking;
    }

    private Booking findOwnedForUpdate(Long id, AuthPrincipal principal) {
        return findOwnedForUpdate(id, principal, false);
    }

    private Booking findOwnedForUpdate(Long id, AuthPrincipal principal, boolean staffOperation) {
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
        if (!staffOperation || !isStaff(principal)) {
            ensureOwner(booking, principal);
        }
        return booking;
    }

    private boolean isStaff(AuthPrincipal principal) {
        return "ROLE_STAFF".equals(principal.role());
    }

    private void ensureOwner(Booking booking, AuthPrincipal principal) {
        if (isAdmin(principal)) {
            return;
        }
        if (booking.getAccount() == null
                || !principal.id().equals(booking.getAccount().getAccountId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Booking not found");
        }
    }

    private boolean isAdmin(AuthPrincipal principal) {
        return ADMIN_ROLE.equals(principal.role());
    }

    private boolean isEmailVerified(AuthPrincipal principal) {
        return principal.emailVerified() != null && principal.emailVerified() == 1;
    }
}
