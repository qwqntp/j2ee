package com.j2ee.tour.repository;

import com.j2ee.tour.dto.response.AdminStatsResponse;
import com.j2ee.tour.model.Booking;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

public interface BookingRepository extends JpaRepository<Booking, Long>,
        JpaSpecificationExecutor<Booking> {

    @Query("select b.bookingId from Booking b where b.bookingStatus = 'PENDING' "
            + "and b.bookingCreatedAt < :cutoff "
            + "and not exists (select p.paymentId from Payment p where p.booking = b "
            + "and (p.paymentStatus = 'SUCCESS' or (p.paymentStatus = 'PENDING' "
            + "and p.paymentMethod = 'VNPAY' and p.paymentProviderTxnId like 'VNP%'))) "
            + "order by b.bookingCreatedAt, b.bookingId")
    List<Long> findExpiryCandidates(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);
    Optional<Booking> findByBookingCode(String bookingCode);

    Page<Booking> findByAccountAccountId(Long accountId, Pageable pageable);

    @Query("select b.bookingId from Booking b where b.departure.departureId = :departureId order by b.bookingId")
    List<Long> findBookingIdsByDepartureId(@Param("departureId") Long departureId);

    boolean existsByDepartureDepartureId(Long departureId);

    @Query("select b.bookingStatus, count(b) from Booking b group by b.bookingStatus")
    List<Object[]> countByBookingStatusGrouped();

    @Query("select b.departure.tour.tourId, b.departure.tour.tourName, count(b), "
            + "coalesce(sum(b.bookingTotalAmount), 0) from Booking b "
            + "where b.bookingStatus <> 'CANCELLED' "
            + "group by b.departure.tour.tourId, b.departure.tour.tourName "
            + "order by count(b) desc")
    List<Object[]> findTopToursByBookingCount(Pageable pageable);

    @Query("select new com.j2ee.tour.dto.response.AdminStatsResponse$DashboardItem("
            + "b.bookingId, b.bookingCode, b.bookingTotalAmount, b.bookingStatus, b.bookingCreatedAt) "
            + "from Booking b where b.bookingCreatedAt between :from and :to "
            + "order by b.bookingCreatedAt desc, b.bookingId desc")
    List<AdminStatsResponse.DashboardItem> findRecentBetween(
            @Param("from") java.time.LocalDateTime from,
            @Param("to") java.time.LocalDateTime to,
            Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select booking from Booking booking where booking.bookingId = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);
}
