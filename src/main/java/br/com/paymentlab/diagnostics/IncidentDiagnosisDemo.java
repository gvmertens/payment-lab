package br.com.paymentlab.diagnostics;

import com.openai.client.okhttp.OpenAIOkHttpClient;

import java.util.List;

public final class IncidentDiagnosisDemo {

    public static void main(String[] args) {
        var service = new IncidentDiagnosisService(
                new OpenAiDiagnosisModel(OpenAIOkHttpClient.fromEnv(), "gpt-4o"));

        var logs = List.of(
                "payment_reconciled paymentId=89f9a532 status=APPROVED",
                "outbox_publish_attempt paymentId=89f9a532 eventId=a0511c34",
                "consumer_approval_recorded paymentId=89f9a532 eventId=a0511c34",
                "outbox_publish_failed paymentId=89f9a532 eventId=a0511c34 "
                        + "error=\"Simulated crash after delivery\"",
                "outbox_publish_attempt paymentId=89f9a532 eventId=a0511c34",
                "consumer_duplicate_ignored paymentId=89f9a532 eventId=a0511c34",
                "outbox_published paymentId=89f9a532 eventId=a0511c34");

        String eventId = "a0511c34";

        for (var history : List.of(logs, logs.subList(0, 4))) {
            var attempts = IncidentEvidence.publicationAttemptsFor(history, eventId);

            String conclusion = attempts.size() >= 2
                    ? "Reenvio observado nas linhas " + attempts
                    : "Reenvio sem confirmação. Tentativas observadas: " + attempts;

            System.out.println(conclusion);
        }

        var incomplete = logs.subList(0, 4);

        System.out.println(IncidentEvidence.linesFor(logs, "outbox_publish_attempt"));
        System.out.println(IncidentEvidence.linesFor(incomplete, "outbox_publish_attempt"));
        System.out.println(IncidentEvidence.linesFor(logs, "consumer_duplicate_ignored"));
        System.out.println(IncidentEvidence.linesFor(incomplete, "consumer_duplicate_ignored"));

        String incidentQuestion = "O consumidor registrou a aprovação? "
                + "O que falhou na primeira tentativa e por que a segunda "
                + "não registrou outra aprovação?";

        System.out.println("Histórico completo");
        System.out.println(service.diagnose(incidentQuestion, logs));

        System.out.println("\nHistórico incompleto");
        System.out.println(service.diagnose(incidentQuestion, logs.subList(0, 4)));

        System.out.println("\nPossível cobrança duplicada");
        System.out.println(service.diagnose(
                "O cliente foi cobrado duas vezes? Qual evidência falta?", logs));
    }
}
