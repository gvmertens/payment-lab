package br.com.paymentlab.persistence;

import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

import java.sql.SQLException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JdbcPaymentRepositoryTest {

    @Test
    void shouldReturnTheSamePaymentIdWhenTheRequestIsRetried() throws SQLException {
        var dataSource = new PGSimpleDataSource();
        dataSource.setServerNames(new String[]{"localhost"});
        dataSource.setPortNumbers(new int[]{5433});
        dataSource.setDatabaseName("payment_lab");
        dataSource.setUser("payment_lab");
        dataSource.setPassword("payment_lab");

        var repository = new JdbcPaymentRepository(dataSource);
        String key = "jdbc-test-" + UUID.randomUUID();

        UUID firstId = repository.createOrGetPaymentId(key);
        UUID retriedId = repository.createOrGetPaymentId(key);

        assertEquals(firstId, retriedId);

        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM payments WHERE idempotency_key = ?")) {
            statement.setString(1, key);

            try (var rows = statement.executeQuery()) {
                rows.next();
                assertEquals(1L, rows.getLong(1));
            }
        }
    }
}
