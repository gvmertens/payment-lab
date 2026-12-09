package br.com.paymentlab.domain;

import org.junit.jupiter.api.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentServiceTest {

    @Test
    void shouldReturnTheSamePaymentWhenTheRequestIsRetried() {
        PaymentService service = new PaymentService();

        Payment first = service.createPayment("order-123");
        Payment retried = service.createPayment("order-123");

        assertEquals(first.getId(), retried.getId());
        assertEquals(1, service.paymentCount());
    }

    @Test
    void shouldReturnTheSamePaymentForConcurrentRequests() throws Exception {
        PaymentService service = new PaymentService();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        Callable<Payment> request = () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Start signal was not received");
            }
            return service.createPayment("order-123");
        };

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(request);
            var second = executor.submit(request);

            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both requests should be ready");
            start.countDown();

            Payment firstPayment = first.get(5, TimeUnit.SECONDS);
            Payment secondPayment = second.get(5, TimeUnit.SECONDS);

            assertEquals(firstPayment.getId(), secondPayment.getId());
            assertEquals(1, service.paymentCount());
        }
    }
}
