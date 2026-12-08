package br.com.paymentlab.domain;

import lombok.Getter;

public class Payment {

    @Getter
    private PaymentStatus status = PaymentStatus.PENDING;

    public void startProcessing() {
        if (status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Status not PENDING");
        }

        this.status = PaymentStatus.PROCESSING;
    }

    public void approve() {
        if (status != PaymentStatus.PROCESSING) {
            throw new IllegalStateException("Status not PROCESSING");
        }

        this.status = PaymentStatus.APPROVED;
    }
}
