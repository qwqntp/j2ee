package com.j2ee.tour;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.CreateBookingRequest;
import com.j2ee.tour.dto.request.PaymentCreateRequest;
import com.j2ee.tour.dto.request.PaymentUpdateRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.Accommodation;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TourGuide;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.repository.AccommodationRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourGuideRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.BookingService;
import com.j2ee.tour.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PaymentCapIntegrationTests {

    private static final BigDecimal TOTAL = new BigDecimal("1000.00");

    @Autowired private PaymentService paymentService;
    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private PaymentRepository paymentRepository;
    @Autowired private TourDepartureRepository tourDepartureRepository;
    @Autowired private AccountRoleRepository accountRoleRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private AccommodationRepository accommodationRepository;
    @Autowired private TourGuideRepository tourGuideRepository;
    @Autowired private TourRepository tourRepository;

    private Long bookingId;

    @BeforeEach
    void setUp() {
        AccountRole role = new AccountRole();
        role.setRoleName("ROLE_USER");
        role = accountRoleRepository.save(role);

        Account account = new Account();
        account.setUsername("payment-cap-tester");
        account.setPassword("secret");
        account.setAccountEmail("payment-cap-tester@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setAccountCreatedAt(LocalDateTime.now());
        account.setAccountUpdatedAt(LocalDateTime.now());
        account.setRole(role);
        account = accountRepository.save(account);
        AuthPrincipal principal = new AuthPrincipal(
                account.getAccountId(), account.getUsername(), role.getRoleName());

        Accommodation accommodation = new Accommodation();
        accommodation.setAccommodationName("Hotel");
        accommodation.setLocation("HCM");
        accommodation = accommodationRepository.save(accommodation);

        TourGuide guide = new TourGuide();
        guide.setTourGuideName("Guide");
        guide.setTourGuideExperienceYears(1);
        guide = tourGuideRepository.save(guide);

        Tour tour = new Tour();
        tour.setTourName("Tour");
        tour.setTourStatus("OPEN");
        tour.setAccommodation(accommodation);
        tour.setTourGuide(guide);
        tour = tourRepository.save(tour);

        TourDeparture departure = new TourDeparture();
        departure.setTour(tour);
        departure.setDepartureStartDate(LocalDateTime.now().plusDays(7));
        departure.setDepartureEndDate(LocalDateTime.now().plusDays(9));
        departure.setDepartureCapacity(4);
        departure.setDepartureBookedSlots(0);
        departure.setDeparturePrice(new BigDecimal("500.00"));
        departure.setDepartureStatus("OPEN");
        departure.setDepartureCreatedAt(LocalDateTime.now());
        departure = tourDepartureRepository.save(departure);

        bookingId = bookingService.create(
                new CreateBookingRequest(departure.getDepartureId(), 2, "note"), principal).id();
    }

    @Test
    void successfulPaymentRecordsOnlyTheOutstandingBalance() {
        recordSuccess(new BigDecimal("300.00"));

        var response = paymentService.create(
                new PaymentCreateRequest(bookingId, "CASH", null, "SUCCESS"));

        assertEquals(0, new BigDecimal("700.00").compareTo(response.amount()));
        assertEquals("PAID", booking().getBookingStatus());
        assertEquals(0, TOTAL.compareTo(
                paymentRepository.sumSuccessfulPayments(bookingId, null)));
    }

    @Test
    void successfulPaymentOnFullyPaidBookingIsRejected() {
        recordSuccess(TOTAL);

        ApiException exception = assertThrows(ApiException.class, () -> paymentService.create(
                new PaymentCreateRequest(bookingId, "CASH", null, "SUCCESS")));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals(0, TOTAL.compareTo(
                paymentRepository.sumSuccessfulPayments(bookingId, null)));
    }

    @Test
    void updateClampsSuccessToRemainingExcludingItself() {
        recordSuccess(new BigDecimal("300.00"));
        var pending = paymentService.create(new PaymentCreateRequest(bookingId, "CASH", "txn-pending"));

        var response = paymentService.update(pending.id(),
                new PaymentUpdateRequest("CASH", null, "SUCCESS"));

        assertEquals(0, new BigDecimal("700.00").compareTo(response.amount()));
        assertEquals("PAID", booking().getBookingStatus());
        assertEquals(0, TOTAL.compareTo(
                paymentRepository.sumSuccessfulPayments(bookingId, null)));
    }

    private void recordSuccess(BigDecimal amount) {
        Payment payment = new Payment();
        payment.setBooking(booking());
        payment.setPaymentAmount(amount);
        payment.setPaymentMethod("CASH");
        payment.setPaymentStatus("SUCCESS");
        payment.setPaymentPaidAt(LocalDateTime.now());
        payment.setPaymentCreatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
    }

    private Booking booking() {
        return bookingRepository.findById(bookingId).orElseThrow();
    }
}
