package com.j2ee.tour.service;

import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.CreateRefundRequest;
import com.j2ee.tour.dto.request.RefundUpdateRequest;
import com.j2ee.tour.dto.response.RefundResponse;
import com.j2ee.tour.model.Refund;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.repository.RefundRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

@Service
public class RefundService {
    private static final Set<String> RESERVED_STATUSES = Set.of("REQUESTED", "APPROVED", "DONE");

    // DONE is absent: it is terminal. Rejections can be re-requested (subject to the
    // reserved-amount cap), but no other status changes are legal.
    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            "REQUESTED", Set.of("APPROVED", "REJECTED"),
            "APPROVED", Set.of("DONE", "REJECTED"),
            "REJECTED", Set.of("REQUESTED")
    );

    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final AuditLogService auditLogService;

    // shortcut: legacy constructor keeps unit tests simple; Spring injects the audit service.
    public RefundService(PaymentRepository paymentRepository, RefundRepository refundRepository) {
        this(paymentRepository, refundRepository, null);
    }

    @Autowired
    public RefundService(PaymentRepository paymentRepository, RefundRepository refundRepository,
                         AuditLogService auditLogService) {
        this.paymentRepository = paymentRepository;
        this.refundRepository = refundRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public PageResponse<RefundResponse> list(Pageable pageable) {
        return PageResponse.from(refundRepository.findAll(pageable), RefundResponse::from);
    }

    @Transactional(readOnly = true)
    public List<RefundResponse> listMine(Long accountId, Long bookingId) {
        return refundRepository.findByAccountAndBooking(accountId, bookingId).stream()
                .map(RefundResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public RefundResponse get(Long id) {
        return RefundResponse.from(find(id));
    }

    @Transactional
    public RefundResponse request(Long paymentId, CreateRefundRequest request) {
        var payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new NoSuchElementException("Payment not found"));
        if (!"SUCCESS".equals(payment.getPaymentStatus())) {
            throw new IllegalStateException("Only successful payments can be refunded");
        }
        if (refundRepository.sumReservedRefunds(paymentId).add(request.amount()).compareTo(payment.getPaymentAmount()) > 0) {
            throw new IllegalStateException("Refund amount exceeds payment amount");
        }

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setBooking(payment.getBooking());
        refund.setRefundAmount(request.amount());
        refund.setRefundReason(request.reason());
        refund.setRefundStatus("REQUESTED");
        refund.setRefundRequestedAt(LocalDateTime.now());
        return RefundResponse.from(refundRepository.save(refund));
    }

    /**
     * Reserves a refund for whatever is still refundable on a successful payment.
     * Used by the departure-cancel cascade; a no-op when the payment is not
     * refundable or already fully reserved.
     */
    @Transactional
    public void requestRemaining(Long paymentId, String reason) {
        var payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new NoSuchElementException("Payment not found"));
        if (!"SUCCESS".equals(payment.getPaymentStatus())) {
            return;
        }
        var remaining = payment.getPaymentAmount()
                .subtract(refundRepository.sumReservedRefunds(paymentId));
        if (remaining.signum() <= 0) {
            return;
        }

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setBooking(payment.getBooking());
        refund.setRefundAmount(remaining);
        refund.setRefundReason(reason);
        refund.setRefundStatus("REQUESTED");
        refund.setRefundRequestedAt(LocalDateTime.now());
        refundRepository.save(refund);
    }

    @Transactional
    public RefundResponse update(Long id, RefundUpdateRequest request) {
        Refund refund = find(id);
        String previousStatus = refund.getRefundStatus();
        String newStatus = request.status();
        boolean statusChanged = newStatus != null && !newStatus.equals(previousStatus);

        // Validate before mutating: an illegal transition must not leave a dirty refund behind.
        if (statusChanged) {
            assertTransition(previousStatus, newStatus);
            if ("REJECTED".equals(previousStatus) && RESERVED_STATUSES.contains(newStatus)) {
                var payment = paymentRepository.findByIdForUpdate(refund.getPayment().getPaymentId())
                        .orElseThrow(() -> new NoSuchElementException("Payment not found"));
                if (refundRepository.sumReservedRefunds(payment.getPaymentId()).add(refund.getRefundAmount())
                        .compareTo(payment.getPaymentAmount()) > 0) {
                    throw new IllegalStateException("Refund amount exceeds payment amount");
                }
            }
        }

        if (request.reason() != null) {
            refund.setRefundReason(request.reason());
        }
        if (statusChanged) {
            refund.setRefundStatus(newStatus);
            if (RESERVED_STATUSES.contains(newStatus) && !"REQUESTED".equals(newStatus)) {
                refund.setRefundProcessedAt(LocalDateTime.now());
            } else if ("REJECTED".equals(newStatus) || "REQUESTED".equals(newStatus)) {
                refund.setRefundProcessedAt("REJECTED".equals(newStatus) ? LocalDateTime.now() : null);
            }
        }
        RefundResponse response = RefundResponse.from(refundRepository.save(refund));
        audit("REFUND", id, "REFUND_MODERATION", null, previousStatus + "->" + newStatus);
        return response;
    }

    @Transactional
    public void delete(Long id) {
        refundRepository.delete(find(id));
    }

    private static void assertTransition(String from, String to) {
        Set<String> targets = ALLOWED_TRANSITIONS.get(from);
        if (targets == null || !targets.contains(to)) {
            throw new IllegalStateException("Invalid refund status transition: " + from + " -> " + to);
        }
    }

    private void audit(String type, Long id, String action, Long actor, String details) {
        if (auditLogService != null) auditLogService.record(type, id, action, actor, details);
    }

    private Refund find(Long id) {
        return refundRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Refund not found"));
    }
}
