package br.com.paymentlab.diagnosis;

import br.com.paymentlab.diagnostics.IncidentDiagnosisService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
