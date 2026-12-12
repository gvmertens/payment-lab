package br.com.paymentlab.processor;

import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;
import br.com.paymentlab.gateway.PaymentGateway;
import br.com.paymentlab.gateway.PaymentProcessor;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class PaymentProcessorTest {

    @Test
    void shouldMarkPaymentAsPendingConfirmationWhenChargeTimesOut() {
        var gateway = new TimeoutAfterChargeGateway();
        var processor = new PaymentProcessor(gateway);
        var payment = new Payment();

        processor.process(payment, new BigDecimal("100.00"));

        assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());
        assertEquals(1, gateway.chargeCalls);
    }

    @Test
    void shouldApproveAfterReconciliationWithoutChargingAgain() {
        var gateway = new TimeoutAfterChargeGateway();
        var processor = new PaymentProcessor(gateway);
        var payment = new Payment();

        processor.process(payment, new BigDecimal("100.00"));
        assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());

        processor.reconcile(payment);

        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
        assertEquals(1, gateway.chargeCalls);
    }

    @Test
    void shouldKeepPaymentPendingWhenReconciliationIsInconclusive() {
        var gateway = new TimeoutAfterChargeGateway();
        var processor = new PaymentProcessor(gateway);
        var payment = new Payment();

        processor.process(payment, new BigDecimal("100.00"));
        gateway.statuses.put(payment.getId(), PaymentStatus.PENDING_CONFIRMATION);

        processor.reconcile(payment);

        assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());
        assertEquals(1, gateway.chargeCalls);
    }

    @Test
    void shouldRestorePaymentWithItsOriginalIdAndStatus() {
        UUID originalId = UUID.randomUUID();

        Payment restored = Payment.restore(originalId, PaymentStatus.PENDING_CONFIRMATION);

        assertEquals(originalId, restored.getId());
        assertEquals(PaymentStatus.PENDING_CONFIRMATION, restored.getStatus());
    }

    private static final class TimeoutAfterChargeGateway implements PaymentGateway {
        private final Map<UUID, PaymentStatus> statuses = new HashMap<>();
        private int chargeCalls;

        @Override
        public void charge(UUID paymentId, BigDecimal amount) throws TimeoutException {
            chargeCalls++;
            statuses.put(paymentId, PaymentStatus.APPROVED);
            throw new TimeoutException("Response lost after charge");
        }


        @Override
        public PaymentStatus findStatus(UUID paymentId) {
            return statuses.getOrDefault(paymentId, PaymentStatus.PENDING_CONFIRMATION);
        }

    }
}
