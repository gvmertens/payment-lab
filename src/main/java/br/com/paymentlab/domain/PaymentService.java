package br.com.paymentlab.domain;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PaymentService {

    Map<String, Payment> paymentsByIdempotencyKey = new ConcurrentHashMap<>();

    public Payment createPayment(String idempotencyKey){
        return paymentsByIdempotencyKey.computeIfAbsent(
                idempotencyKey, key -> new Payment());
    }

    public int paymentCount() {
        return this.paymentsByIdempotencyKey.size();
    }
}
