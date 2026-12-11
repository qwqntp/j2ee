package com.j2ee.tour.service;

import com.j2ee.tour.common.ApiException;
import com.j2ee.tour.common.PageResponse;
import com.j2ee.tour.dto.request.PaymentCallbackRequest;
import com.j2ee.tour.dto.request.PaymentCreateRequest;
import com.j2ee.tour.dto.request.PaymentUpdateRequest;
import com.j2ee.tour.dto.response.PaymentResponse;
import com.j2ee.tour.model.Booking;
import com.j2ee.tour.model.Payment;
import com.j2ee.tour.messaging.BusinessEmailOutbox;
import com.j2ee.tour.repository.BookingRepository;
import com.j2ee.tour.repository.PaymentRepository;
import com.j2ee.tour.security.AuthPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class PaymentService {
    private static final String ADMIN_ROLE = "ROLE_ADMIN";

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentSignatureService paymentSignatureService;
    private final InvoiceService invoiceService;
    private final Clock clock;
    private final BusinessEmailOutbox outbox;
    // shortcut: optional setter keeps legacy constructors and their unit tests intact.
    private AuditLogService auditLogService;

    @Autowired(required = false)
    public void setAuditLogService(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    private void audit(String type, Long id, String action, Long actor, String details) {
        if (auditLogService != null) auditLogService.record(type, id, action, actor, details);
    }

    public PaymentService(BookingRepository bookingRepository,
                          PaymentRepository paymentRepository,
                          PaymentSignatureService paymentSignatureService,
                          InvoiceService invoiceService,
                          Clock clock, BusinessEmailOutbox outbox) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.paymentSignatureService = paymentSignatureService;
        this.invoiceService = invoiceService;
        this.clock = clock;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> list(Pageable pageable) {
        return PageResponse.from(paymentRepository.findAll(pageable), PaymentResponse::from);
    }

    @Transactional(readOnly = true)
    public PaymentResponse get(Long id) {
        return PaymentResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> findByBooking(Long bookingId) {
        return paymentRepository.findByBookingBookingId(bookingId).stream()
                .sorted(Comparator
                        .comparing(Payment::getPaymentCreatedAt,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Payment::getPaymentId,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional
    public PaymentResponse handleCallback(Long bookingId, PaymentCallbackRequest request,
                                          AuthPrincipal principal) {
        paymentSignatureService.verify(bookingId, request);
        rejectManagedReference(request.providerTransactionId());
        return applyCallback(bookingId, request, findOwnedBookingForUpdate(bookingId, principal));
    }

    /**
     * Public PSP callback. The HMAC signature proves the request; a provider has no account
     * session, so ownership is deliberately not checked here.
     */
    @Transactional
    public PaymentResponse handlePublicCallback(Long bookingId, PaymentCallbackRequest request) {
        paymentSignatureService.verify(bookingId, request);
        rejectManagedReference(request.providerTransactionId());
        return applyCallback(bookingId, request, lockBooking(bookingId));
    }

    private PaymentResponse applyCallback(Long bookingId, PaymentCallbackRequest request,
                                          Booking booking) {
        var existing = paymentRepository.findByPaymentProviderTxnId(request.providerTransactionId());
        if (existing.isPresent()) {
            if (!bookingId.equals(existing.get().getBooking().getBookingId())) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Provider transaction ID belongs to another booking");
            }
            return PaymentResponse.from(existing.get());
        }

        boolean successful = Boolean.TRUE.equals(request.successful());
        protectManagedAttempts(booking, successful);
        BigDecimal expectedAmount = booking.getBookingTotalAmount();
        if (request.amount().compareTo(expectedAmount) != 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Payment amount does not match booking total");
        }

        Payment payment = new Payment();
        payment.setBooking(booking);
        // The signed callback asserts the full booking total, but a non-managed SUCCESS
        // payment may already be recorded; only the outstanding balance is still collectable.
        payment.setPaymentAmount(successful
                ? requireOutstandingBalance(booking, null)
                : expectedAmount);
        payment.setPaymentMethod(request.method());
        payment.setPaymentProviderTxnId(request.providerTransactionId());
        payment.setPaymentStatus(successful ? "SUCCESS" : "FAILED");
        payment.setPaymentPaidAt(successful ? LocalDateTime.now(clock) : null);
        payment.setPaymentCreatedAt(LocalDateTime.now(clock));
        Payment saved = paymentRepository.save(payment);
        recomputeBookingStatus(booking);
        return PaymentResponse.from(saved);
    }

    /**
     * Demo payment: records a successful card payment for the booking owner.
     * No provider is called and no card data is accepted. The controller that
     * exposes this is gated by app.payment.mock-enabled.
     */
    @Transactional
    public PaymentResponse payMock(Long bookingId, AuthPrincipal principal) {
        Booking booking = findOwnedBookingForUpdate(bookingId, principal);
        String status = booking.getBookingStatus();
        if (!"PENDING".equals(status) && !"PAID".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Booking is not awaiting payment");
        }

        VnpayPaymentService.requireNoUnresolvedAttempt(paymentRepository, bookingId);
        BigDecimal paid = paymentRepository.sumSuccessfulPayments(bookingId);
        if (paid == null) {
            paid = BigDecimal.ZERO;
        }
        if (paid.compareTo(booking.getBookingTotalAmount()) >= 0) {
            return paymentRepository
                    .findFirstByBookingBookingIdAndPaymentStatusOrderByPaymentIdDesc(
                            bookingId, "SUCCESS")
                    .map(PaymentResponse::from)
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                            "Booking is already paid"));
        }

        BigDecimal remaining = booking.getBookingTotalAmount().subtract(paid);
        if (remaining.signum() <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Booking has no amount due");
        }

        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setPaymentAmount(remaining);
        payment.setPaymentMethod("CARD");
        payment.setPaymentProviderTxnId("MOCK-" + UUID.randomUUID());
        payment.setPaymentStatus("SUCCESS");
        payment.setPaymentPaidAt(LocalDateTime.now(clock));
        payment.setPaymentCreatedAt(LocalDateTime.now(clock));
        Payment saved = paymentRepository.save(payment);
        recomputeBookingStatus(booking);
        return PaymentResponse.from(saved);
    }

    @Transactional
    public PaymentResponse create(PaymentCreateRequest request) {
        rejectManagedReference(request.providerTxnId());
        Booking booking = lockBooking(request.bookingId());
        if (request.providerTxnId() != null) {
            var existing = paymentRepository.findByPaymentProviderTxnId(request.providerTxnId());
            if (existing.isPresent()) {
                if (!request.bookingId().equals(existing.get().getBooking().getBookingId())) {
                    throw new ApiException(HttpStatus.CONFLICT,
                            "Provider transaction ID is already used");
                }
                return PaymentResponse.from(existing.get());
            }
        }
        String status = request.status() == null ? "PENDING" : request.status();
        boolean successful = "SUCCESS".equals(status);
        rejectCancelledSuccess(booking, successful);
        protectManagedAttempts(booking, successful);
        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setPaymentAmount(successful
                ? requireOutstandingBalance(booking, null)
                : booking.getBookingTotalAmount());
        payment.setPaymentMethod(request.paymentMethod());
        payment.setPaymentProviderTxnId(request.providerTxnId());
        payment.setPaymentStatus(status);
        payment.setPaymentPaidAt(successful ? LocalDateTime.now(clock) : null);
        payment.setPaymentCreatedAt(LocalDateTime.now(clock));
        Payment saved = paymentRepository.save(payment);
        recomputeBookingStatus(booking);
        return PaymentResponse.from(saved);
    }

    @Transactional
    public PaymentResponse update(Long id, PaymentUpdateRequest request) {
        rejectManagedReference(request.providerTxnId());
        Booking booking = lockPaymentBooking(id);
        Payment payment = lockPayment(id);
        rejectManagedReference(payment.getPaymentProviderTxnId());
        boolean leavingSuccessful = "SUCCESS".equals(payment.getPaymentStatus())
                && request.status() != null && !"SUCCESS".equals(request.status());
        if (leavingSuccessful
                && ("CONFIRMED".equals(booking.getBookingStatus())
                || "COMPLETED".equals(booking.getBookingStatus()))) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cannot change the status of a successful payment for a confirmed or completed booking");
        }
        boolean becomingSuccessful = !"SUCCESS".equals(payment.getPaymentStatus())
                && "SUCCESS".equals(request.status());
        rejectCancelledSuccess(booking, becomingSuccessful);
        protectManagedAttempts(booking, becomingSuccessful);
        // Read the cap before dirtying the payment: the JPQL query auto-flushes, and the
        // schema rejects a SUCCESS payment without paid_at.
        BigDecimal successfulAmount = becomingSuccessful
                ? requireOutstandingBalance(booking, id)
                : null;

        if (request.providerTxnId() != null) {
            paymentRepository.findByPaymentProviderTxnId(request.providerTxnId())
                    .filter(existing -> !existing.getPaymentId().equals(id))
                    .ifPresent(existing -> {
                        throw new IllegalStateException("Provider transaction ID is already used");
                    });
            payment.setPaymentProviderTxnId(request.providerTxnId());
        }
        if (request.paymentMethod() != null) {
            payment.setPaymentMethod(request.paymentMethod());
        }
        if (request.status() != null) {
            payment.setPaymentStatus(request.status());
        }
        if (successfulAmount != null) {
            payment.setPaymentAmount(successfulAmount);
        }
        payment.setPaymentPaidAt(resolvePaidAt(payment.getPaymentStatus(), payment.getPaymentPaidAt()));
        Payment saved = paymentRepository.save(payment);
        recomputeBookingStatus(booking);
        audit("PAYMENT", id, "PAYMENT_STATUS", null, request.status());
        return PaymentResponse.from(saved);
    }

    @Transactional
    public void delete(Long id) {
        Booking booking = lockPaymentBooking(id);
        Payment payment = lockPayment(id);
        rejectManagedReference(payment.getPaymentProviderTxnId());
        protectManagedAttempts(booking, false);
        if ("SUCCESS".equals(payment.getPaymentStatus())
                && ("CONFIRMED".equals(booking.getBookingStatus())
                || "COMPLETED".equals(booking.getBookingStatus()))) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cannot delete a successful payment for a confirmed or completed booking");
        }
        paymentRepository.delete(payment);
        recomputeBookingStatus(booking);
    }

    /**
     * Successful payments are capped at what the booking still owes; the read happens
     * while the booking row is locked by the caller, so concurrent writers serialize.
     */
    private BigDecimal requireOutstandingBalance(Booking booking, Long excludePaymentId) {
        BigDecimal paid = paymentRepository.sumSuccessfulPayments(booking.getBookingId(), excludePaymentId);
        if (paid == null) {
            paid = BigDecimal.ZERO;
        }
        BigDecimal remaining = booking.getBookingTotalAmount().subtract(paid);
        if (remaining.signum() <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Booking has no outstanding amount to pay");
        }
        return remaining;
    }

    private LocalDateTime resolvePaidAt(String status, LocalDateTime currentPaidAt) {
        if ("SUCCESS".equals(status)) {
            return currentPaidAt == null ? LocalDateTime.now(clock) : currentPaidAt;
        }
        return null;
    }

    private void recomputeBookingStatus(Booking booking) {
        recomputeBookingStatus(booking, null);
    }

    void recomputeBookingStatus(Booking booking, String settlementMethod) {
        String status = booking.getBookingStatus();
        if (!"PENDING".equals(status) && !"PAID".equals(status)) {
            return;
        }
        BigDecimal paid = paymentRepository.sumSuccessfulPayments(booking.getBookingId());
        String newStatus = paid.compareTo(booking.getBookingTotalAmount()) >= 0 ? "PAID" : "PENDING";
        if (!newStatus.equals(status)) {
            booking.setBookingStatus(newStatus);
            bookingRepository.save(booking);
            if ("PAID".equals(newStatus)) {
                if (settlementMethod == null) {
                    invoiceService.createForPaidBooking(booking);
                } else {
                    invoiceService.createForPaidBooking(booking, settlementMethod);
                }
                outbox.enqueue(booking, "PAYMENT_SUCCEEDED");
            } else {
                invoiceService.markUnpaidForBooking(booking.getBookingId());
            }
        } else if ("PENDING".equals(newStatus)) {
            invoiceService.markUnpaidForBooking(booking.getBookingId());
        }
    }

    private Booking lockBooking(Long id) {
        return bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Booking not found"));
    }

    private Booking lockPaymentBooking(Long id) {
        return lockBooking(paymentRepository.findBookingIdByPaymentId(id)
                .orElseThrow(() -> new NoSuchElementException("Payment not found")));
    }

    private Payment lockPayment(Long id) {
        return paymentRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Payment not found"));
    }

    private Booking findOwnedBookingForUpdate(Long id, AuthPrincipal principal) {
        return ensureOwned(lockBooking(id), principal);
    }

    private void rejectCancelledSuccess(Booking booking, boolean addingSuccessfulPayment) {
        if (addingSuccessfulPayment && "CANCELLED".equals(booking.getBookingStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cannot record a successful payment for a cancelled booking");
        }
    }

    private void protectManagedAttempts(Booking booking, boolean addingSuccessfulPayment) {
        var attempts = VnpayPaymentService.managedAttempts(paymentRepository, booking.getBookingId());
        boolean pending = attempts.stream().anyMatch(p -> "PENDING".equals(p.getPaymentStatus()));
        if (pending) {
            throw new ApiException(HttpStatus.CONFLICT, "A VNPay payment is still unresolved for this booking");
        }
        if (addingSuccessfulPayment && attempts.stream().anyMatch(p -> "SUCCESS".equals(p.getPaymentStatus()))) {
            // The legacy paths record a full booking amount, not a partial balance.
            throw new ApiException(HttpStatus.CONFLICT, "This booking already has a successful VNPay payment");
        }
    }

    private static void rejectManagedReference(String reference) {
        if (VnpayPaymentService.isManagedReference(reference)) {
            throw new ApiException(HttpStatus.CONFLICT, "Managed VNPay payments can only be updated by VNPay IPN");
        }
    }

    private Booking ensureOwned(Booking booking, AuthPrincipal principal) {
        if (ADMIN_ROLE.equals(principal.role())) {
            return booking;
        }
        if (booking.getAccount() == null
                || !principal.id().equals(booking.getAccount().getAccountId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Booking not found");
        }
        return booking;
    }

    private Payment find(Long id) {
        return paymentRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Payment not found"));
    }
}
