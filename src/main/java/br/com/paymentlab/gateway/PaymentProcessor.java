package br.com.paymentlab.gateway;

import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;

import java.math.BigDecimal;
import java.util.concurrent.TimeoutException;

public class PaymentProcessor {

    private final PaymentGateway gateway;

    public PaymentProcessor(PaymentGateway gateway) {
        this.gateway = gateway;
    }

    public void process(Payment payment, BigDecimal amount){
        payment.startProcessing();
        try {
            gateway.charge(payment.getId(), amount);
        } catch (TimeoutException e) {
            payment.markAsPendingConfirmation();
            return;
        }
        payment.approve();
    }

    public void reconcile(Payment payment) {
        if (payment.getStatus() == PaymentStatus.PENDING_CONFIRMATION) {
            PaymentStatus status = gateway.findStatus(payment.getId());
            switch (status) {
                case APPROVED -> payment.approve();
                case REJECTED -> payment.reject();
            }
        }
    }
}
