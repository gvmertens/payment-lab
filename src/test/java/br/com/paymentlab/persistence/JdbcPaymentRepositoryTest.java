package br.com.paymentlab.persistence;

import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
            assertThrows(IdempotencyConflictException.class,
                    () -> repository.createOrGetPaymentId(key, new BigDecimal("200.00")));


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
            try (var connection = dataSource.getConnection();
                 var statement = connection.prepareStatement(
                         "UPDATE payments SET status = ? WHERE id = ?")) {
                statement.setString(1, PaymentStatus.PENDING_CONFIRMATION.name());
                statement.setObject(2, paymentId);
                assertEquals(1, statement.executeUpdate());
            }

            Payment restored = secondRepository.findById(paymentId)
                    .orElseThrow(() -> new AssertionError("Expected to find payment " + paymentId));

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
            Payment restored = repository.findById(paymentId)
                    .orElseThrow(() -> new AssertionError("Expected to find payment " + paymentId));
            assertEquals(PaymentStatus.PROCESSING, restored.getStatus());
        } finally {
            deletePaymentByKey(dataSource, key);
        }
    }

    private static long countPaymentsByKey(PGSimpleDataSource dataSource, String key) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);

            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), "COUNT(*) should return one row");
                return rows.getLong(1);
            }
        }
    }

    private static BigDecimal selectAmountByKey(PGSimpleDataSource dataSource, String key) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT amount FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);

            try (var rows = statement.executeQuery()) {
                assertTrue(rows.next(), "COUNT(*) should return one row");
                return rows.getBigDecimal(1);
            }
        }
    }

    private static void deletePaymentByKey(PGSimpleDataSource dataSource, String key) throws SQLException {

        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "DELETE FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);
            statement.executeUpdate();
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
}
