package br.com.paymentlab.diagnostics;

import java.util.ArrayList;
import java.util.List;

public final class IncidentEvidence {

    private IncidentEvidence() {
    }

    public static List<Integer> linesFor(List<String> logs, String eventType) {
        var lines = new ArrayList<Integer>();

        for (int index = 0; index < logs.size(); index++) {
            String type = logs.get(index).strip().split("\\s+", 2)[0];
            if (type.equals(eventType)) {
                lines.add(index + 1);
            }
        }

        return List.copyOf(lines);
    }

    public static List<Integer> publicationAttemptsFor(List<String> logs, String eventId) {
        String eventField = "eventId=" + eventId;

        return linesFor(logs, "outbox_publish_attempt").stream()
                .filter(line -> List.of(logs.get(line - 1).strip().split("\\s+"))
                        .contains(eventField))
                .toList();
    }
}
