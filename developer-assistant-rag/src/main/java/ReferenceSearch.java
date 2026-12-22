import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class ReferenceSearch {

    public record Reference(Path path, int lineNumber, String snippet,
                            int contextStartLine, List<String> context) {
        public Reference {
            context = List.copyOf(context);
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || args.length > 3) {
            throw new IllegalArgumentException(
                    "Usage: java ReferenceSearch.java <project-directory> <identifier> [context-lines]");
        }

        int contextLines = args.length == 3 ? Integer.parseInt(args[2]) : 0;
        List<Reference> references = search(Path.of(args[0]), args[1], contextLines);
        if (references.isEmpty()) {
            System.out.println("No references found for " + args[1]);
        }

        for (Reference reference : references) {
            System.out.printf("%s:%d: %s%n",
                    reference.path(), reference.lineNumber(), reference.snippet().strip());
            if (contextLines > 0) {
                for (int index = 0; index < reference.context().size(); index++) {
                    int lineNumber = reference.contextStartLine() + index;
                    String marker = lineNumber == reference.lineNumber() ? ">" : " ";
                    System.out.printf("%s %4d | %s%n",
                            marker, lineNumber, reference.context().get(index));
                }
                System.out.println();
            }
        }
    }

    public static List<Reference> search(Path project, String identifier, int contextLines)
            throws IOException {
        if (!identifier.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalArgumentException("Expected a SQL identifier");
        }
        if (contextLines < 0) {
            throw new IllegalArgumentException("Context lines must be nonnegative");
        }

        Path root = project.toRealPath();
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("Project path must be a directory");
        }

        Pattern token = Pattern.compile(
                "(?<![A-Za-z0-9_$])" + Pattern.quote(identifier) + "(?![A-Za-z0-9_$])");
        var references = new ArrayList<Reference>();

        for (String directory : List.of("src", "docker")) {
            Path source = root.resolve(directory);
            if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                try (var files = Files.walk(source)) {
                    for (Path file : files.filter(ReferenceSearch::isSourceFile).sorted().toList()) {
                        collectReferences(root, file, token, contextLines, references);
                    }
                }
            }
        }
        return List.copyOf(references);
    }

    private static boolean isSourceFile(Path path) {
        String name = path.getFileName().toString();
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                && (name.endsWith(".java") || name.endsWith(".sql"));
    }

    private static void collectReferences(Path root, Path file, Pattern token,
                                          int contextLines, List<Reference> references)
            throws IOException {
        List<String> lines = Files.readAllLines(file);
        Path relativePath = root.relativize(file);
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (token.matcher(line).find()) {
                int start = index - Math.min(index, contextLines);
                int end = index + 1 + Math.min(lines.size() - index - 1, contextLines);
                references.add(new Reference(
                        relativePath, index + 1, line, start + 1, lines.subList(start, end)));
            }
        }
    }
}
