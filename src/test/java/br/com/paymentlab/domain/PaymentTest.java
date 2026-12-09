package br.com.paymentlab.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentTest {

    @Test
    void shouldStartProcessingWhenPaymentIsPending(){
        Payment payment = new Payment();
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        payment.startProcessing();
        assertEquals(PaymentStatus.PROCESSING, payment.getStatus());
    }

    @Test
    void shouldRejectStartingAnAlreadyProcessingPayment(){
        Payment payment = new Payment();
        payment.startProcessing();
        assertThrows(IllegalStateException.class, payment::startProcessing);
        assertEquals(PaymentStatus.PROCESSING, payment.getStatus());
    }

    @Test
    void shouldMarkAsPendingConfirmationWhenPaymentIsProcessing(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.markAsPendingConfirmation();
        assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());
    }

    @Test
    void shouldRejectMarkingAPendingPaymentAsPendingConfirmation(){
        Payment payment = new Payment();
        assertThrows(IllegalStateException.class, payment::markAsPendingConfirmation);
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
    }

    @Test
    void shouldApproveWhenPaymentIsProcessing(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.approve();
        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
    }

    @Test
    void shouldRejectWhenPaymentIsProcessing(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.reject();
        assertEquals(PaymentStatus.REJECTED, payment.getStatus());
    }

    @Test
    void shouldRejectWhenPaymentIsPendingConfirmation(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.markAsPendingConfirmation();
        payment.reject();
        assertEquals(PaymentStatus.REJECTED, payment.getStatus());
    }

    @Test
    void shouldRejectApprovingARejectedPayment() {
        Payment payment = new Payment();
        payment.startProcessing();
        payment.reject();

        assertThrows(IllegalStateException.class, payment::approve);
        assertEquals(PaymentStatus.REJECTED, payment.getStatus());
    }

    @Test
    void shouldRejectStartingARejectedPayment() {
        Payment payment = new Payment();
        payment.startProcessing();
        payment.reject();

        assertThrows(IllegalStateException.class, payment::startProcessing);
        assertEquals(PaymentStatus.REJECTED, payment.getStatus());
    }

    @Test
    void shouldApproveWhenPaymentIsPendingConfirmation(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.markAsPendingConfirmation();
        payment.approve();
        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
    }

    @Test
    void shouldRejectApprovingAnAlreadyApprovedPayment(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.approve();
        assertThrows(IllegalStateException.class, payment::approve);
        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
    }

    @Test
    void shouldRejectApprovingAPendingPayment() {
        Payment payment = new Payment();
        assertThrows(IllegalStateException.class, payment::approve);
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
    }

    @Test
    void shouldRejectStartingAnAlreadyApprovedPayment(){
        Payment payment = new Payment();
        payment.startProcessing();
        payment.approve();
        assertThrows(IllegalStateException.class, payment::startProcessing);
        assertEquals(PaymentStatus.APPROVED, payment.getStatus());
    }

    @Test
    void shouldRejectStartingWhilePaymentIsPendingConfirmation() {
        Payment payment = new Payment();
        payment.startProcessing();
        payment.markAsPendingConfirmation();

        assertThrows(IllegalStateException.class, payment::startProcessing);

        assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());
    }
}
