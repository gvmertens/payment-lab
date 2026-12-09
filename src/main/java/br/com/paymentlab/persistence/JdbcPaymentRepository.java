package br.com.paymentlab.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

public final class JdbcPaymentRepository {

    private static final String INSERT_PAYMENT = """
            INSERT INTO payments (id, idempotency_key, status)
            VALUES (?, ?, 'PENDING')
            ON CONFLICT (idempotency_key) DO NOTHING
            RETURNING id
            """;

    private static final String SELECT_PAYMENT_ID = """
            SELECT id
            FROM payments
            WHERE idempotency_key = ?
            """;

    private final DataSource dataSource;

    public JdbcPaymentRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public UUID createOrGetPaymentId(String idempotencyKey) throws SQLException {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key must not be blank");
        }

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(true);

            try (var statement = connection.prepareStatement(INSERT_PAYMENT)) {
                statement.setObject(1, UUID.randomUUID());
                statement.setString(2, idempotencyKey);

                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        return rows.getObject("id", UUID.class);
                    }
                }
            }

            try (var statement = connection.prepareStatement(SELECT_PAYMENT_ID)) {
                statement.setString(1, idempotencyKey);

                try (var rows = statement.executeQuery()) {
                    if (rows.next()) {
                        return rows.getObject("id", UUID.class);
                    }
                }
            }

            throw new SQLException("Payment was missing after an idempotency key conflict");
        }
    }
}
