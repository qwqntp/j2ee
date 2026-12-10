package com.j2ee.tour;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.dto.request.TourRatingRequest;
import com.j2ee.tour.model.Account;
import com.j2ee.tour.model.AccountRole;
import com.j2ee.tour.model.Accommodation;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Tour;
import com.j2ee.tour.model.TourDeparture;
import com.j2ee.tour.model.TourGuide;
import com.j2ee.tour.repository.AccountRepository;
import com.j2ee.tour.repository.AccountRoleRepository;
import com.j2ee.tour.repository.AccommodationRepository;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.TourDepartureRepository;
import com.j2ee.tour.repository.TourGuideRepository;
import com.j2ee.tour.repository.TourRatingRepository;
import com.j2ee.tour.repository.TourRepository;
import com.j2ee.tour.security.AuthPrincipal;
import com.j2ee.tour.service.TourRatingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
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
class RatingModerationIntegrationTests {

    @Autowired private TourRatingService ratingService;
    @Autowired private BookingRepository bookingRepository;

    @Autowired private AccountRoleRepository accountRoleRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private AccommodationRepository accommodationRepository;
    @Autowired private TourGuideRepository tourGuideRepository;
    @Autowired private TourRatingRepository tourRatingRepository;
    @Autowired private TourRepository tourRepository;
    @Autowired private TourDepartureRepository tourDepartureRepository;

    private Tour tour;
    private Booking booking;
    private AuthPrincipal principal;

    @BeforeEach
    void setUp() {
        AccountRole role = new AccountRole();
        role.setRoleName("USER");
        role = accountRoleRepository.save(role);

        Account account = new Account();
        account.setUsername("rating-tester");
        account.setPassword("secret");
        account.setAccountEmail("rating-tester@example.com");
        account.setEmailVerified(1);
        account.setStatus(1);
        account.setAccountCreatedAt(LocalDateTime.now());
        account.setAccountUpdatedAt(LocalDateTime.now());
        account.setRole(role);
        account = accountRepository.save(account);
        principal = new AuthPrincipal(account.getAccountId(), account.getUsername(), role.getRoleName());

        Accommodation accommodation = new Accommodation();
        accommodation.setAccommodationName("Hotel");
        accommodation.setLocation("HCM");
        accommodation = accommodationRepository.save(accommodation);

        TourGuide guide = new TourGuide();
        guide.setTourGuideName("Guide");
        guide.setTourGuideExperienceYears(1);
        guide = tourGuideRepository.save(guide);

        tour = new Tour();
        tour.setTourName("Rated tour");
        tour.setTourStatus("OPEN");
        tour.setAccommodation(accommodation);
        tour.setTourGuide(guide);
        tour = tourRepository.save(tour);

        TourDeparture departure = new TourDeparture();
        departure.setTour(tour);
        departure.setDepartureStartDate(LocalDateTime.now().minusDays(5));
        departure.setDepartureEndDate(LocalDateTime.now().minusDays(3));
        departure.setDepartureCapacity(2);
        departure.setDepartureBookedSlots(0);
        departure.setDeparturePrice(new BigDecimal("500.00"));
        departure.setDepartureStatus("OPEN");
        departure.setDepartureCreatedAt(LocalDateTime.now());
        departure = tourDepartureRepository.save(departure);

        booking = new Booking();
        booking.setBookingCode(String.format("R%015d", Math.abs(System.nanoTime() % 1_000_000_000_000_000L)));
        booking.setBookingCreatedAt(LocalDateTime.now());
        booking.setBookingGuestCount(1);
        booking.setBookingUnitPrice(new BigDecimal("500.00"));
        booking.setBookingSubtotal(new BigDecimal("500.00"));
        booking.setBookingDiscountAmount(BigDecimal.ZERO);
        booking.setBookingTotalAmount(new BigDecimal("500.00"));
        booking.setBookingStatus("PAID");
        booking.setAccount(account);
        booking.setDeparture(departure);
        booking = bookingRepository.save(booking);
    }

    @Test
    void paidBookingCannotBeRated() {
        ApiException error = assertThrows(ApiException.class, () -> ratingService.create(
                tour.getTourId(), new TourRatingRequest(booking.getBookingId(), 5, "Great"), principal));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @Test
    void completedBookingRatingIsPublicImmediately() {
        booking.setBookingStatus("COMPLETED");
        booking = bookingRepository.save(booking);

        var created = ratingService.create(tour.getTourId(),
                new TourRatingRequest(booking.getBookingId(), 5, "Great"), principal);

        assertEquals("APPROVED", created.status());
        var publicPage = ratingService.list(tour.getTourId(), PageRequest.of(0, 20));
        assertEquals(1, publicPage.ratingCount());
        assertEquals(new BigDecimal("5.00"), publicPage.averageRating());
    }

    @Test
    void completedBookingBeforeDepartureEndsCannotBeRated() {
        TourDeparture departure = booking.getDeparture();
        departure.setDepartureStartDate(LocalDateTime.now().plusDays(1));
        departure.setDepartureEndDate(LocalDateTime.now().plusDays(3));
        tourDepartureRepository.save(departure);
        booking.setBookingStatus("COMPLETED");
        booking = bookingRepository.save(booking);

        ApiException error = assertThrows(ApiException.class, () -> ratingService.create(
                tour.getTourId(), new TourRatingRequest(booking.getBookingId(), 5, "Great"), principal));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @Test
    void rejectedRatingIsExcludedFromPublicAverage() {
        booking.setBookingStatus("COMPLETED");
        booking = bookingRepository.save(booking);
        var created = ratingService.create(tour.getTourId(),
                new TourRatingRequest(booking.getBookingId(), 5, "Great"), principal);

        var rating = tourRatingRepository.findById(created.id()).orElseThrow();
        rating.setRatingStatus("REJECTED");
        tourRatingRepository.save(rating);

        var publicPage = ratingService.list(tour.getTourId(), PageRequest.of(0, 20));
        assertEquals(0, publicPage.ratingCount());
        assertEquals(new BigDecimal("0.00"), publicPage.averageRating());
    }

    @Test
    void adminDeleteDropsPublicAverage() {
        booking.setBookingStatus("COMPLETED");
        booking = bookingRepository.save(booking);
        var created = ratingService.create(tour.getTourId(),
                new TourRatingRequest(booking.getBookingId(), 4, "Good"), principal);
        assertEquals(1, ratingService.list(tour.getTourId(), PageRequest.of(0, 20)).ratingCount());

        ratingService.delete(created.id());

        var publicPage = ratingService.list(tour.getTourId(), PageRequest.of(0, 20));
        assertEquals(0, publicPage.ratingCount());
        assertEquals(new BigDecimal("0.00"), publicPage.averageRating());
    }
}
