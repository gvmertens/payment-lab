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

        System.out.println(service.diagnosePublicationRetry("a0511c34", logs));
        System.out.println(service.diagnosePublicationRetry("a0511c34", logs.subList(0, 4)));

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

        System.out.println("\nCaso 8 — Reenvio com resultado desconhecido");
        System.out.println(service.diagnose(
                "Houve reenvio do evento e qual foi o resultado da segunda tentativa?",
                List.of(
                        "outbox_publish_attempt paymentId=p1 eventId=e1",
                        "outbox_publish_failed paymentId=p1 eventId=e1",
                        "outbox_publish_attempt paymentId=p1 eventId=e1")));

        System.out.println("\nCaso 9 — Publicação confirmada");
        System.out.println(service.diagnose(
                "A publicação foi confirmada? O consumidor registrou a aprovação?",
                List.of(
                        "outbox_publish_attempt paymentId=p1 eventId=e1",
                        "outbox_published paymentId=p1 eventId=e1")));

        System.out.println("\nCaso 10 — Histórico com dois pagamentos");
        System.out.println(service.diagnose(
                "O consumidor registrou a aprovação do pagamento p2?",
                List.of(
                        "payment_reconciled paymentId=p1 status=APPROVED",
                        "consumer_approval_recorded paymentId=p1 eventId=e1",
                        "payment_reconciled paymentId=p2 status=APPROVED",
                        "outbox_published paymentId=p2 eventId=e2")));
    }
}
