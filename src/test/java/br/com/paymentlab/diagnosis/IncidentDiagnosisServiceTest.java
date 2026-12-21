package br.com.paymentlab.diagnosis;

import br.com.paymentlab.diagnostics.IncidentDiagnosisService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class IncidentDiagnosisServiceTest {

    @Test
    void shouldRejectCitationOutsideTheEvidence() {
        var service = new IncidentDiagnosisService(prompt ->
                new IncidentDiagnosisService.Diagnosis(
                        "O evento foi reenviado.",
                        List.of(new IncidentDiagnosisService.Finding(
                                "Houve uma segunda tentativa.", List.of(5))),
                        List.of()));

        var logs = List.of(
                "payment_reconciled status=APPROVED",
                "outbox_publish_attempt eventId=a0511c34",
                "consumer_approval_recorded eventId=a0511c34",
                "outbox_publish_failed error=\"Simulated crash after delivery\"");

        var error = assertThrows(IllegalStateException.class,
                () -> service.diagnose("O evento foi reenviado?", logs));

        assertEquals("Invalid evidence line: 5", error.getMessage());
    }

    @Test
    void shouldNotCountAttemptsForDifferentEventsAsRetry() {
        var service = new IncidentDiagnosisService(prompt -> {
            throw new AssertionError("Retry diagnosis should use the logs directly");
        });

        var logs = List.of(
                "outbox_publish_attempt paymentId=p1 eventId=e1",
                "outbox_publish_attempt paymentId=p1 eventId=e2");

        var diagnosis = service.diagnosePublicationRetry("e1", logs);

        assertEquals(List.of(1), diagnosis.findings().getFirst().lines());
        assertEquals(1, diagnosis.findings().size());
        assertFalse(diagnosis.unknowns().isEmpty());
    }

    @Test
    void shouldLeaveRetryUnconfirmedWhenHistoryIsEmpty() {
        var diagnosis = serviceWithoutModel().diagnosePublicationRetry("e1", List.of());

        assertTrue(diagnosis.findings().isEmpty());
        assertFalse(diagnosis.unknowns().isEmpty());
    }

    @Test
    void shouldMatchTheExactEventId() {
        var logs = List.of(
                "outbox_publish_attempt paymentId=p1 eventId=e1",
                "outbox_publish_attempt paymentId=p1 eventId=e10");

        var diagnosis = serviceWithoutModel().diagnosePublicationRetry("e1", logs);

        assertEquals(List.of(1), diagnosis.findings().getFirst().lines());
        assertFalse(diagnosis.unknowns().isEmpty());
    }

    @Test
    void shouldConfirmRetryWhenAttemptsAreInterleaved() {
        var logs = List.of(
                "outbox_publish_attempt paymentId=p1 eventId=e1",
                "outbox_publish_attempt paymentId=p1 eventId=e2",
                "outbox_publish_attempt paymentId=p1 eventId=e1");

        var diagnosis = serviceWithoutModel().diagnosePublicationRetry("e1", logs);

        assertEquals(List.of(1, 3), diagnosis.findings().getFirst().lines());
        assertTrue(diagnosis.unknowns().isEmpty());
    }

    private static IncidentDiagnosisService serviceWithoutModel() {
        return new IncidentDiagnosisService(prompt -> {
            throw new AssertionError("Retry diagnosis should use the logs directly");
        });
    }
}
