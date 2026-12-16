package br.com.paymentlab.outbox;

import javax.sql.DataSource;
import java.sql.SQLException;

public final class ApprovedPaymentConsumer {

    private static final System.Logger LOG = System.getLogger(ApprovedPaymentConsumer.class.getName());

    private static final String RECORD_APPROVAL = """
            INSERT INTO approved_payments (event_id, payment_id)
            VALUES (?, ?)
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final DataSource dataSource;

    public ApprovedPaymentConsumer(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public void accept(OutboxPublisher.OutboxEvent event) {
        if (!"PaymentApproved".equals(event.eventType())) {
            throw new IllegalArgumentException("Unsupported event: " + event.eventType());
        }

        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(RECORD_APPROVAL)) {
            statement.setObject(1, event.id());
            statement.setObject(2, event.paymentId());
            int inserted = statement.executeUpdate();
            String action = inserted == 1
                    ? "consumer_approval_recorded"
                    : "consumer_duplicate_ignored";

            LOG.log(System.Logger.Level.INFO, "{0} paymentId={1} eventId={2}",
                    action, event.paymentId(), event.id());
        } catch (SQLException e) {
            throw new IllegalStateException("Could not record approval for " + event.id(), e);
        }
    }
}
