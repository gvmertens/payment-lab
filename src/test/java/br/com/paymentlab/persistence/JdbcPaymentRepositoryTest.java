package br.com.paymentlab.persistence;

import br.com.paymentlab.application.PaymentApplicationService;
import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;
import br.com.paymentlab.gateway.PaymentGateway;
import br.com.paymentlab.gateway.PaymentProcessor;
import br.com.paymentlab.outbox.OutboxPublisher;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class JdbcPaymentRepositoryTest {

    @Test
    void shouldReturnTheSamePaymentIdWhenTheRequestIsRetried() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            UUID firstId = repository.createOrGetPaymentId(key, new BigDecimal("100.00"));
            UUID retriedId = repository.createOrGetPaymentId(key, new BigDecimal("100.00"));

            assertEquals(firstId, retriedId);
            assertEquals(1L, countPaymentsByKey(dataSource, key));
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldRejectReusingTheKeyWithADifferentAmount() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            repository.createOrGetPaymentId(key, new BigDecimal("100.00"));
            assertThrows(IdempotencyConflictException.class, () -> repository.createOrGetPaymentId(key, new BigDecimal("200.00")));


            BigDecimal storedAmount = selectAmountByKey(dataSource, key);
            assertNotNull(storedAmount);
            assertEquals(0, new BigDecimal("100.00").compareTo(storedAmount));
            assertEquals(1L, countPaymentsByKey(dataSource, key));
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldReturnTheSamePaymentIdForConcurrentRequests() throws Exception {
        var dataSource = createDataSource();
        var firstRepository = new JdbcPaymentRepository(dataSource);
        var secondRepository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();
        var start = new CountDownLatch(1);

        try {
            try (var executor = Executors.newFixedThreadPool(2)) {
                var first = executor.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return firstRepository.createOrGetPaymentId(key, new BigDecimal("100.00"));
                });

                var second = executor.submit(() -> {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return secondRepository.createOrGetPaymentId(key, new BigDecimal("100.00"));
                });

                start.countDown();

                UUID firstId = first.get(5, TimeUnit.SECONDS);
                UUID secondId = second.get(5, TimeUnit.SECONDS);

                assertEquals(firstId, secondId);
                assertEquals(1L, countPaymentsByKey(dataSource, key));
            }
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldReturnTheSamePaymentForIdSearch() throws Exception {
        var dataSource = createDataSource();
        var firstRepository = new JdbcPaymentRepository(dataSource);
        var secondRepository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            UUID paymentId = firstRepository.createOrGetPaymentId(key, new BigDecimal("100.00"));
            try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("UPDATE payments SET status = ? WHERE id = ?")) {
                statement.setString(1, PaymentStatus.PENDING_CONFIRMATION.name());
                statement.setObject(2, paymentId);
                assertEquals(1, statement.executeUpdate());
            }

            Payment restored = secondRepository.findById(paymentId).orElseThrow(() -> new AssertionError("Expected to find payment " + paymentId));

            assertEquals(paymentId, restored.getId());
            assertEquals(PaymentStatus.PENDING_CONFIRMATION, restored.getStatus());

        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldReturnTrueWhenUpdatingPaymentFromPendingToProcessing() throws Exception {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            UUID paymentId = repository.createOrGetPaymentId(key, new BigDecimal("100.00"));
            assertTrue(repository.updateStatus(paymentId, PaymentStatus.PENDING, PaymentStatus.PROCESSING));
            assertFalse(repository.updateStatus(paymentId, PaymentStatus.PENDING, PaymentStatus.PENDING_CONFIRMATION));
            Payment restored = repository.findById(paymentId).orElseThrow(() -> new AssertionError("Expected to find payment " + paymentId));
            assertEquals(PaymentStatus.PROCESSING, restored.getStatus());
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldPersistApprovalAfterReloadingPendingPayment() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();
        try {
            BigDecimal amount = new BigDecimal("100.00");
            UUID paymentId = repository.createOrGetPaymentId(key, amount);
            Payment payment = repository.findById(paymentId).orElseThrow();
            var gateway = new TimeoutAfterChargeGateway();
            var processor = new PaymentProcessor(gateway);

            assertTrue(repository.updateStatus(paymentId, PaymentStatus.PENDING, PaymentStatus.PROCESSING));

            processor.process(payment, amount);

            assertEquals(PaymentStatus.PENDING_CONFIRMATION, payment.getStatus());
            assertTrue(repository.updateStatus(paymentId, PaymentStatus.PROCESSING, payment.getStatus()));

            var restartedRepository = new JdbcPaymentRepository(dataSource);
            var restartedProcessor = new PaymentProcessor(gateway);

            Payment restored = restartedRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.PENDING_CONFIRMATION, restored.getStatus());

            restartedProcessor.reconcile(restored);

            assertEquals(PaymentStatus.APPROVED, restored.getStatus());
            assertTrue(restartedRepository.updateStatus(paymentId, PaymentStatus.PENDING_CONFIRMATION, restored.getStatus()));

            Payment persisted = restartedRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.APPROVED, persisted.getStatus());
            assertEquals(1, gateway.chargeCalls);
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldRecoverInterruptedProcessingWithoutChargingAgain() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        var gateway = new TimeoutAfterChargeGateway();
        var amount = new BigDecimal("100.00");
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            UUID paymentId = repository.createOrGetPaymentId(key, amount);

            assertTrue(repository.updateStatus(paymentId, PaymentStatus.PENDING, PaymentStatus.PROCESSING));

            assertThrows(TimeoutException.class, () -> gateway.charge(paymentId, amount));

            var recoveryRepository = new JdbcPaymentRepository(dataSource);
            var recoveryProcessor = new PaymentProcessor(gateway);
            Payment restored = recoveryRepository.findById(paymentId).orElseThrow();

            assertEquals(PaymentStatus.PROCESSING, restored.getStatus());

            restored.markAsPendingConfirmation();
            assertTrue(recoveryRepository.updateStatus(paymentId, PaymentStatus.PROCESSING, restored.getStatus()));

            recoveryProcessor.reconcile(restored);

            assertEquals(PaymentStatus.APPROVED, restored.getStatus());
            assertTrue(recoveryRepository.updateStatus(paymentId, PaymentStatus.PENDING_CONFIRMATION, restored.getStatus()));

            Payment persisted = recoveryRepository.findById(paymentId).orElseThrow();
            assertEquals(PaymentStatus.APPROVED, persisted.getStatus());
            assertEquals(1, gateway.chargeCalls);
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldMoveProcessingToPendingConfirmationOnlyWhenDeadlineExpires() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();
        Instant deadline = Instant.parse("2026-12-15T12:00:00Z");

        try {
            UUID id = repository.createOrGetPaymentId(key, new BigDecimal("100.00"));
            assertTrue(repository.startProcessing(id, deadline));

            assertFalse(repository.moveExpiredProcessingToPendingConfirmation(id, deadline.minusSeconds(1)));
            assertEquals(PaymentStatus.PROCESSING, repository.findById(id).orElseThrow().getStatus());

            assertTrue(repository.moveExpiredProcessingToPendingConfirmation(id, deadline));
            assertEquals(PaymentStatus.PENDING_CONFIRMATION, repository.findById(id).orElseThrow().getStatus());

            assertFalse(repository.moveExpiredProcessingToPendingConfirmation(id, deadline));
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldRecoverPaymentThroughApplicationService() throws SQLException {
        var dataSource = createDataSource();
        var gateway = new TimeoutAfterChargeGateway();
        var clock = Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC);
        var timeout = Duration.ofSeconds(30);
        String key = "jdbc-test-" + UUID.randomUUID();

        var firstRepository = new JdbcPaymentRepository(dataSource);
        var firstService = new PaymentApplicationService(firstRepository, new PaymentProcessor(gateway), clock, timeout);

        var secondRepository = new JdbcPaymentRepository(dataSource);
        var secondService = new PaymentApplicationService(secondRepository, new PaymentProcessor(gateway), clock, timeout);

        try {
            Payment pending = firstService.submit(key, new BigDecimal("100.00"));
            assertEquals(PaymentStatus.PENDING_CONFIRMATION, pending.getStatus());

            Payment recovered = secondService.recover(pending.getId());
            assertEquals(PaymentStatus.APPROVED, recovered.getStatus());

            Payment stored = secondRepository.findById(pending.getId()).orElseThrow();
            assertEquals(PaymentStatus.APPROVED, stored.getStatus());
            assertEquals(1, gateway.chargeCalls);
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    @Test
    void shouldPersistApprovalAndEnqueueOnlyOneEventAfterRecovery() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        var gateway = new TimeoutAfterChargeGateway();
        var clock = Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC);
        var timeout = Duration.ofSeconds(30);
        String key = "jdbc-test-" + UUID.randomUUID();

        var firstService = new PaymentApplicationService(repository, new PaymentProcessor(gateway), clock, timeout);
        var recoveryService = new PaymentApplicationService(new JdbcPaymentRepository(dataSource), new PaymentProcessor(gateway), clock, timeout);

        try {
            Payment pending = firstService.submit(key, new BigDecimal("100.00"));
            UUID paymentId = pending.getId();

            assertEquals(PaymentStatus.PENDING_CONFIRMATION, pending.getStatus());

            Payment approved = recoveryService.recover(paymentId);
            Payment retried = recoveryService.recover(paymentId);

            assertEquals(PaymentStatus.APPROVED, approved.getStatus());
            assertEquals(PaymentStatus.APPROVED, retried.getStatus());
            assertEquals(PaymentStatus.APPROVED, repository.findById(paymentId).orElseThrow().getStatus());
            assertEquals(1, gateway.chargeCalls);

            try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("""
                    SELECT event_type, published_at
                    FROM payment_outbox
                    WHERE payment_id = ?
                    """)) {
                statement.setObject(1, paymentId);

                try (var rows = statement.executeQuery()) {
                    assertTrue(rows.next(), "Expected an outbox event");
                    assertEquals("PaymentApproved", rows.getString("event_type"));
                    assertNull(rows.getObject("published_at"));
                    assertFalse(rows.next(), "Expected exactly one outbox event");
                }
            }

            var delivered = new ArrayList<OutboxPublisher.OutboxEvent>();
            var publisher = new OutboxPublisher(dataSource, delivered::add);

            publisher.publishPending(10);
            publisher.publishPending(10);

            assertEquals(1, delivered.size());
            assertEquals(paymentId, delivered.getFirst().paymentId());
            assertEquals("PaymentApproved", delivered.getFirst().eventType());

        } finally {
            try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("""
                    DELETE FROM payment_outbox
                    WHERE payment_id IN (
                        SELECT id FROM payments WHERE idempotency_key = ?
                    )
                    """)) {
                statement.setString(1, key);
                statement.executeUpdate();
            } finally {
                deletePaymentByKey(dataSource, key);
            }
        }
    }

    private static long countPaymentsByKey(PGSimpleDataSource dataSource, String key) throws SQLException {
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("SELECT COUNT(*) FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);

            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), "COUNT(*) should return one row");
                return rows.getLong(1);
            }
        }
    }

    private static BigDecimal selectAmountByKey(PGSimpleDataSource dataSource, String key) throws SQLException {
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement("SELECT amount FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);

            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), "COUNT(*) should return one row");
                return rows.getBigDecimal(1);
            }
        }
    }

    private static void deletePaymentByKey(PGSimpleDataSource dataSource, String key) throws SQLException {
        try (var connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement("""
                    DELETE FROM payment_outbox
                    WHERE payment_id IN (
                        SELECT id FROM payments WHERE idempotency_key = ?
                    )
                    """)) {
                statement.setString(1, key);
                statement.executeUpdate();
            }

            try (var statement = connection.prepareStatement("DELETE FROM payments WHERE idempotency_key = ?")) {
                statement.setString(1, key);
                statement.executeUpdate();
            }
        }
    }

    private static PGSimpleDataSource createDataSource() {
        var dataSource = new PGSimpleDataSource();
        dataSource.setServerNames(new String[]{"localhost"});
        dataSource.setPortNumbers(new int[]{5433});
        dataSource.setDatabaseName("payment_lab");
        dataSource.setUser("payment_lab");
        dataSource.setPassword("payment_lab");
        return dataSource;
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
