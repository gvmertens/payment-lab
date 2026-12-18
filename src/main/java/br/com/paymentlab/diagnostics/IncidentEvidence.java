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
}
