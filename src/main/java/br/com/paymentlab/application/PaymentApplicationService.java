package br.com.paymentlab.application;

import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;
import br.com.paymentlab.gateway.PaymentProcessor;
import br.com.paymentlab.persistence.JdbcPaymentRepository;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.UUID;

public final class PaymentApplicationService {

    private static final System.Logger LOG = System.getLogger(PaymentApplicationService.class.getName());

    private final JdbcPaymentRepository repository;
    private final PaymentProcessor processor;
    private final Clock clock;
    private final Duration processingTimeout;

    public PaymentApplicationService(
            JdbcPaymentRepository repository,
            PaymentProcessor processor,
            Clock clock,
            Duration processingTimeout) {
        if (processingTimeout.isZero() || processingTimeout.isNegative()) {
            throw new IllegalArgumentException("Processing timeout must be positive");
        }

        this.repository = repository;
        this.processor = processor;
        this.clock = clock;
        this.processingTimeout = processingTimeout;
    }

    public Payment submit(String idempotencyKey, BigDecimal amount) throws SQLException {
        UUID id = repository.createOrGetPaymentId(idempotencyKey, amount);

        boolean started = repository.startProcessing(id, clock.instant().plus(processingTimeout));

        if (!started) {
            return loadPayment(id);
        }

        Payment payment = Payment.restore(id, PaymentStatus.PENDING);
        processor.process(payment, amount);

        repository.updateStatus(id, PaymentStatus.PROCESSING, payment.getStatus());
        return loadPayment(id);
    }

    public Payment recover(UUID id) throws SQLException {
        Payment payment = loadPayment(id);

        if (payment.getStatus() == PaymentStatus.PROCESSING) {
            repository.moveExpiredProcessingToPendingConfirmation(id, clock.instant());
            payment = loadPayment(id);
        }

        if (payment.getStatus() != PaymentStatus.PENDING_CONFIRMATION) {
            return payment;
        }

        processor.reconcile(payment);

        PaymentStatus reconciledStatus = payment.getStatus();
        if (reconciledStatus != PaymentStatus.PENDING_CONFIRMATION) {
            boolean updated = repository.updateStatus(
                    id, PaymentStatus.PENDING_CONFIRMATION, reconciledStatus);

            if (updated) {
                LOG.log(System.Logger.Level.INFO, "payment_reconciled paymentId={0} status={1}",
                        id, reconciledStatus);
            }

            return loadPayment(id);
        }

        return payment;
    }

    private Payment loadPayment(UUID id) throws SQLException {
        return repository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Payment not found: " + id));
    }
}
