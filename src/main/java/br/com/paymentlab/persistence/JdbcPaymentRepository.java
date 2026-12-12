package br.com.paymentlab.persistence;

import br.com.paymentlab.domain.Payment;
import br.com.paymentlab.domain.PaymentStatus;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

public final class JdbcPaymentRepository {

    private static final String INSERT_PAYMENT = """
            INSERT INTO payments (id, idempotency_key, status, amount)
            VALUES (?, ?, 'PENDING', ?)
            ON CONFLICT (idempotency_key) DO NOTHING
            RETURNING id
            """;

    private static final String SELECT_PAYMENT_ID = """
            SELECT id, amount
            FROM payments
            WHERE idempotency_key = ?
            """;

    private static final String SELECT_PAYMENT_BY_ID = """
            SELECT id, status
            FROM payments
            WHERE id = ?
            """;

    private static final String UPDATE_STATUS = """
            UPDATE payments
            SET status = ?
            WHERE id = ? AND status = ?
            """;

    private final DataSource dataSource;

    public JdbcPaymentRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<Payment> findById(UUID id) throws SQLException {
        if (id == null) {
            throw new IllegalArgumentException("ID is required");
        }

        try (Connection connection = dataSource.getConnection()) {
            try (var statement = connection.prepareStatement(SELECT_PAYMENT_BY_ID)) {
                statement.setObject(1, id);

                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }

                    UUID storedId = rows.getObject("id", UUID.class);
                    PaymentStatus storedStatus = PaymentStatus.valueOf(rows.getString("status"));
                    return Optional.of(Payment.restore(storedId, storedStatus));

                }
            }
        }
    }

    public UUID createOrGetPaymentId(String idempotencyKey, BigDecimal value) throws SQLException, IdempotencyConflictException {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key must not be blank");
        }

        if (value == null) {
            throw new IllegalArgumentException("Payment amount is required");
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);

            try (var statement = connection.prepareStatement(INSERT_PAYMENT)) {
                statement.setObject(1, UUID.randomUUID());
                statement.setString(2, idempotencyKey);
                statement.setBigDecimal(3, value);

                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        return rows.getObject("id", UUID.class);
                    }
                }
            }

            try (var statement = connection.prepareStatement(SELECT_PAYMENT_ID)) {
                statement.setString(1, idempotencyKey);

                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) {
                        throw new SQLException("Payment was missing after an idempotency key conflict");
                    }

                    BigDecimal storedAmount = rows.getBigDecimal("amount");
                    if (storedAmount == null || storedAmount.compareTo(value) != 0) {
                        throw new IdempotencyConflictException(
                                "Idempotency key is already used with a different or unknown amount");
                    }

                    return rows.getObject("id", UUID.class);
                }
            }
        }
    }

    public boolean updateStatus(UUID id, PaymentStatus expectedStatus, PaymentStatus newStatus) throws SQLException {
        if (id == null) {
            throw new IllegalArgumentException("Payment ID is required");
        }

        if (expectedStatus == null || newStatus == null) {
            throw new IllegalArgumentException("Expected and New Statuses are required");
        }

        try (Connection connection = dataSource.getConnection();
             var statement = connection.prepareStatement(UPDATE_STATUS)) {
            statement.setString(1, newStatus.name());
            statement.setObject(2, id);
            statement.setString(3, expectedStatus.name());

            return statement.executeUpdate() == 1;
        }
    }
}
