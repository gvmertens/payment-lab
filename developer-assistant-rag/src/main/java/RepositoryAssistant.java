import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.responses.ResponseCreateParams;

import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Collectors;

public final class RepositoryAssistant {

    public static void main(String[] args) throws IOException {
        if (args.length < 3 || args.length > 4
                || (args.length == 4 && !"--preview".equals(args[3]))) {
            throw new IllegalArgumentException(
                    "Usage: RepositoryAssistant <project-directory> <identifier> <question> [--preview]");
        }

        var sources = EvidencePrompt.select(ReferenceSearch.search(Path.of(args[0]), args[1], 8));
        if (sources.isEmpty()) {
            System.out.println("Não encontrei fontes para o identificador " + args[1] + ".");
            return;
        }

        String prompt = EvidencePrompt.build(args[2], sources);
        if (args.length == 4) {
            System.out.println(prompt);
            return;
        }

        var client = OpenAIOkHttpClient.fromEnv();
        var request = ResponseCreateParams.builder()
                .model("gpt-4o")
                .input(prompt)
                .store(false)
                .build();

        String answer = client.responses().create(request).outputOrThrow().stream()
                .flatMap(item -> item.message().stream())
                .flatMap(message -> message.contentOrThrow().stream())
                .flatMap(content -> content.outputText().stream())
                .map(text -> text.textOrThrow())
                .collect(Collectors.joining("\n"));

        if (answer.isBlank()) {
            throw new IllegalStateException("O modelo não retornou uma resposta em texto.");
        }
        System.out.println(answer);
    }
}
