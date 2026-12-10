package br.com.paymentlab.gateway;

import br.com.paymentlab.domain.PaymentStatus;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

public interface PaymentGateway {

    void charge(UUID paymentId, BigDecimal amount) throws TimeoutException;

    PaymentStatus findStatus(UUID paymentId);
}
