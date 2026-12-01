package com.j2ee.tour.repository;

import com.j2ee.tour.model.Refund;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface RefundRepository extends JpaRepository<Refund, Long> {
    boolean existsByPaymentPaymentId(Long paymentId);

    @Query("select coalesce(sum(refund.refundAmount), 0) from Refund refund "
            + "where refund.payment.paymentId = :paymentId "
            + "and refund.refundStatus in ('REQUESTED', 'APPROVED', 'DONE')")
    BigDecimal sumReservedRefunds(@Param("paymentId") Long paymentId);

    @Query("select r from Refund r where r.booking.account.accountId = :accountId "
            + "and (:bookingId is null or r.booking.bookingId = :bookingId) "
            + "order by r.refundRequestedAt desc, r.refundId desc")
    List<Refund> findByAccountAndBooking(@Param("accountId") Long accountId,
                                         @Param("bookingId") Long bookingId);
}