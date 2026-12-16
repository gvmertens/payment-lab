package br.com.paymentlab.persistence;

import br.com.paymentlab.application.PaymentApplicationService;
import br.com.paymentlab.domain.PaymentStatus;
import br.com.paymentlab.gateway.PaymentGateway;
import br.com.paymentlab.gateway.PaymentProcessor;
import br.com.paymentlab.outbox.ApprovedPaymentConsumer;
import br.com.paymentlab.outbox.OutboxPublisher;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class OutboxPublisherIntegrationTest {

    @Test
    void shouldRedeliverTheSameEventWithoutRecordingApprovalTwice() throws SQLException {
        var dataSource = createDataSource();
        var repository = new JdbcPaymentRepository(dataSource);
        var gateway = new TimeoutAfterChargeGateway();
        var service = new PaymentApplicationService(
                repository, new PaymentProcessor(gateway),
                Clock.systemUTC(), Duration.ofSeconds(30));
        var deliveryIds = new ArrayList<UUID>();
        String key = "jdbc-test-" + UUID.randomUUID();

        try {
            var pending = service.submit(key, new BigDecimal("100.00"));
            UUID paymentId = pending.getId();
            assertEquals(PaymentStatus.PENDING_CONFIRMATION, pending.getStatus());
            assertEquals(PaymentStatus.APPROVED, service.recover(paymentId).getStatus());

            var firstConsumer = new ApprovedPaymentConsumer(dataSource);
            var firstPublisher = new OutboxPublisher(dataSource, event -> {
                assertEquals(paymentId, event.paymentId());
                firstConsumer.accept(event);
                deliveryIds.add(event.id());
                throw new IllegalStateException("Simulated crash after delivery");
            });

            var failure = assertThrows(
                    IllegalStateException.class, () -> firstPublisher.publishPending(10));
            assertEquals("Simulated crash after delivery", failure.getMessage());
            assertEquals(1, deliveryIds.size());
            assertFalse(isPublished(dataSource, deliveryIds.getFirst()));

            var restartedConsumer = new ApprovedPaymentConsumer(dataSource);
            var restartedPublisher = new OutboxPublisher(dataSource, event -> {
                assertEquals(paymentId, event.paymentId());
                restartedConsumer.accept(event);
                deliveryIds.add(event.id());
            });

            restartedPublisher.publishPending(10);

            assertEquals(2, deliveryIds.size());
            assertEquals(deliveryIds.getFirst(), deliveryIds.getLast());
            assertTrue(isPublished(dataSource, deliveryIds.getFirst()));
            assertEquals(1L, countApprovals(dataSource, paymentId));
        } finally {
            deleteTestData(dataSource, key);
        }
    }

    private static boolean isPublished(PGSimpleDataSource dataSource, UUID eventId)
            throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                     SELECT published_at IS NOT NULL AS published
                     FROM payment_outbox
                     WHERE id = ?
                     """)) {
            statement.setObject(1, eventId);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), "Expected to find the outbox event");
                return rows.getBoolean("published");
            }
        }
    }

    private static long countApprovals(PGSimpleDataSource dataSource, UUID paymentId)
            throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                     SELECT COUNT(*)
                     FROM approved_payments
                     WHERE payment_id = ?
                     """)) {
            statement.setObject(1, paymentId);
            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next());
                return rows.getLong(1);
            }
        }
    }

    private static void deleteTestData(PGSimpleDataSource dataSource, String key)
            throws SQLException {
        try (var connection = dataSource.getConnection();
             var approval = connection.prepareStatement("""
                     DELETE FROM approved_payments
                     WHERE payment_id IN (
                         SELECT id FROM payments WHERE idempotency_key = ?
                     )
                     """);
             var outbox = connection.prepareStatement("""
                     DELETE FROM payment_outbox
                     WHERE payment_id IN (
                         SELECT id FROM payments WHERE idempotency_key = ?
                     )
                     """);
             var payment = connection.prepareStatement("""
                     DELETE FROM payments WHERE idempotency_key = ?
                     """)) {
            approval.setString(1, key);
            approval.executeUpdate();

            outbox.setString(1, key);
            outbox.executeUpdate();

            payment.setString(1, key);
            payment.executeUpdate();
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

        @Override
        public void charge(UUID paymentId, BigDecimal amount) throws TimeoutException {
            statuses.put(paymentId, PaymentStatus.APPROVED);
            throw new TimeoutException("Response lost after charge");
        }

        @Override
        public PaymentStatus findStatus(UUID paymentId) {
            return statuses.getOrDefault(paymentId, PaymentStatus.PENDING_CONFIRMATION);
        }
    }
}
