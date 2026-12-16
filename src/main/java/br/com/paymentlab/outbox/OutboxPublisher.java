package br.com.paymentlab.outbox;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class OutboxPublisher {

    private static final System.Logger LOG = System.getLogger(OutboxPublisher.class.getName());

    private static final String SELECT_PENDING = """
            SELECT id, payment_id, event_type
            FROM payment_outbox
            WHERE published_at IS NULL
            ORDER BY created_at, id
            LIMIT ?
            """;

    private static final String MARK_PUBLISHED = """
            UPDATE payment_outbox
            SET published_at = CURRENT_TIMESTAMP
            WHERE id = ? AND published_at IS NULL
            """;

    private final DataSource dataSource;
    private final Consumer<OutboxEvent> send;

    public OutboxPublisher(DataSource dataSource, Consumer<OutboxEvent> send) {
        this.dataSource = dataSource;
        this.send = send;
    }

    public void publishPending(int batchSize) throws SQLException {
        if (batchSize < 1) {
            throw new IllegalArgumentException("Batch size must be positive");
        }

        for (OutboxEvent event : findPending(batchSize)) {
            LOG.log(System.Logger.Level.INFO, "outbox_publish_attempt paymentId={0} eventId={1}",
                    event.paymentId(), event.id());
            try {
                send.accept(event);
                markPublished(event.id());
                LOG.log(System.Logger.Level.INFO, "outbox_published paymentId={0} eventId={1}",
                        event.paymentId(), event.id());
            } catch (SQLException | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING,
                        "outbox_publish_failed paymentId=" + event.paymentId()
                                + " eventId=" + event.id(), e);
                throw e;
            }
        }
    }

    private List<OutboxEvent> findPending(int batchSize) throws SQLException {
        var events = new ArrayList<OutboxEvent>();

        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(SELECT_PENDING)) {
            statement.setInt(1, batchSize);

            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    events.add(new OutboxEvent(rows.getObject("id", UUID.class), rows.getObject("payment_id", UUID.class), rows.getString("event_type")));
                }
            }
        }

        return events;
    }

    private void markPublished(UUID eventId) throws SQLException {
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(MARK_PUBLISHED)) {
            statement.setObject(1, eventId);
            statement.executeUpdate();
        }
    }

    public record OutboxEvent(UUID id, UUID paymentId, String eventType) {
    }
}
