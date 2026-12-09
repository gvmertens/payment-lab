package br.com.paymentlab.domain;

import lombok.Getter;

import java.util.UUID;

public class Payment {

    @Getter
    private final UUID id = UUID.randomUUID();

    @Getter
    private PaymentStatus status = PaymentStatus.PENDING;

    public void startProcessing() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Status not PENDING");
        }

        this.status = PaymentStatus.PROCESSING;
    }

    public void markAsPendingConfirmation(){
        if (status != PaymentStatus.PROCESSING) {
            throw new IllegalStateException("Status not PROCESSING");
        }

        this.status = PaymentStatus.PENDING_CONFIRMATION;
    }

    public void approve() {
        if (status != PaymentStatus.PROCESSING && status != PaymentStatus.PENDING_CONFIRMATION) {
            throw new IllegalStateException("Cannot approve payment in status " + status);
        }

        this.status = PaymentStatus.APPROVED;
    }

    public void reject() {
        if (status != PaymentStatus.PROCESSING && status != PaymentStatus.PENDING_CONFIRMATION) {
            throw new IllegalStateException("Cannot reject payment in status " + status);
        }

        this.status = PaymentStatus.REJECTED;
    }
}
