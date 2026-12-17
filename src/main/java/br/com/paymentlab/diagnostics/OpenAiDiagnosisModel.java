package br.com.paymentlab.diagnostics;

import br.com.paymentlab.diagnostics.IncidentDiagnosisService.Diagnosis;
import br.com.paymentlab.diagnostics.IncidentDiagnosisService.DiagnosisModel;
import br.com.paymentlab.diagnostics.IncidentDiagnosisService.Finding;
import com.openai.client.OpenAIClient;
import com.openai.models.responses.ResponseCreateParams;

import java.util.List;

public final class OpenAiDiagnosisModel implements DiagnosisModel {

    private final OpenAIClient client;
    private final String model;

    public OpenAiDiagnosisModel(OpenAIClient client, String model) {
        this.client = client;
        this.model = model;
    }

    @Override
    public Diagnosis generate(String prompt) {
        var request = ResponseCreateParams.builder().model(model).input(prompt).store(false)
                .text(DiagnosisResponse.class).build();

        DiagnosisResponse response = client.responses().create(request).outputOrThrow().stream()
                .flatMap(item -> item.message().stream())
                .flatMap(message -> message.contentOrThrow().stream())
                .flatMap(content -> content.outputText().stream()).findFirst().orElseThrow(()
                        -> new IllegalStateException("The model did not return a diagnosis"));

        List<Finding> findings = response.findings.stream().map(finding
                -> new Finding(finding.claim, List.copyOf(finding.lines))).toList();

        return new Diagnosis(response.summary, findings, List.copyOf(response.unknowns));
    }

    public static final class DiagnosisResponse {
        public String summary;
        public List<FindingResponse> findings;
        public List<String> unknowns;
    }

    public static final class FindingResponse {
        public String claim;
        public List<Integer> lines;
    }
}
