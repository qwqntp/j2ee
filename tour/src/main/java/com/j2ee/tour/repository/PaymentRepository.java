package com.j2ee.tour.repository;

import com.j2ee.tour.model.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findByPaymentProviderTxnId(String providerTransactionId);

    @Query("select p.booking.bookingId from Payment p where p.paymentId = :id")
    Optional<Long> findBookingIdByPaymentId(@Param("id") Long id);

    @Query("select p.booking.bookingId from Payment p "
            + "where p.paymentMethod = 'VNPAY' and p.paymentProviderTxnId = :reference")
    Optional<Long> findVnpayBookingId(@Param("reference") String reference);

    List<Payment> findByBookingBookingIdAndPaymentMethodAndPaymentProviderTxnIdStartingWith(
            Long bookingId, String method, String prefix);

    Optional<Payment> findFirstByBookingBookingIdAndPaymentStatusOrderByPaymentIdDesc(
            Long bookingId, String paymentStatus);

    List<Payment> findByBookingBookingId(Long bookingId);

    boolean existsByBookingBookingId(Long bookingId);

    boolean existsByBookingBookingIdAndPaymentStatus(Long bookingId, String status);

    @Query("select case when count(p) > 0 then true else false end from Payment p "
            + "where p.booking.bookingId = :bookingId and p.paymentStatus = 'PENDING' "
            + "and p.paymentMethod = 'VNPAY' and p.paymentProviderTxnId like 'VNP%'")
    boolean existsUnresolvedVnpayAttempt(@Param("bookingId") Long bookingId);

    long countByPaymentStatus(String status);

    @Query("select coalesce(sum(payment.paymentAmount), 0) from Payment payment "
            + "where payment.paymentStatus = :status")
    BigDecimal sumByPaymentStatus(@Param("status") String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payment from Payment payment where payment.paymentId = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") Long id);

    @Query("select coalesce(sum(payment.paymentAmount), 0) from Payment payment "
            + "where payment.booking.bookingId = :bookingId and payment.paymentStatus = 'SUCCESS'")
    java.math.BigDecimal sumSuccessfulPayments(@Param("bookingId") Long bookingId);

    @Query("select coalesce(sum(payment.paymentAmount), 0) from Payment payment "
            + "where payment.booking.bookingId = :bookingId and payment.paymentStatus = 'SUCCESS' "
            + "and (:excludePaymentId is null or payment.paymentId <> :excludePaymentId)")
    BigDecimal sumSuccessfulPayments(@Param("bookingId") Long bookingId,
                                     @Param("excludePaymentId") Long excludePaymentId);

    @Query("select coalesce(sum(p.paymentAmount), 0) from Payment p "
            + "where p.paymentStatus = 'SUCCESS' and p.paymentPaidAt between :from and :to")
    BigDecimal sumSuccessfulPaymentsBetween(@Param("from") LocalDateTime from,
                                            @Param("to") LocalDateTime to);

    @Query("select count(p) from Payment p "
            + "where p.paymentStatus = 'SUCCESS' and p.paymentPaidAt between :from and :to")
    long countSuccessfulPaymentsBetween(@Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to);

    @Query("select p.booking.departure.tour.tourId, p.booking.departure.tour.tourName, "
            + "coalesce(sum(p.paymentAmount), 0) from Payment p "
            + "where p.paymentStatus = 'SUCCESS' and p.paymentPaidAt between :from and :to "
            + "group by p.booking.departure.tour.tourId, p.booking.departure.tour.tourName "
            + "order by sum(p.paymentAmount) desc")
    List<Object[]> successfulByTour(@Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to);

    @Query("select new com.j2ee.tour.dto.response.AdminStatsResponse$DashboardItem("
            + "p.paymentId, p.paymentProviderTxnId, p.paymentAmount, p.paymentStatus, p.paymentCreatedAt) "
            + "from Payment p where p.paymentStatus = 'FAILED' "
            + "and p.paymentCreatedAt between :from and :to "
            + "order by p.paymentCreatedAt desc, p.paymentId desc")
    List<com.j2ee.tour.dto.response.AdminStatsResponse.DashboardItem> findFailedBetween(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            org.springframework.data.domain.Pageable pageable);

    @Query("select cast(p.paymentPaidAt as date), coalesce(sum(p.paymentAmount), 0) from Payment p "
            + "where p.paymentStatus = 'SUCCESS' and p.paymentPaidAt between :from and :to "
            + "group by cast(p.paymentPaidAt as date) order by cast(p.paymentPaidAt as date)")
    List<Object[]> dailySuccessfulPayments(@Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to);
}
