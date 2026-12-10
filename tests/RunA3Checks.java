import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.tools.ToolProvider;

/** Run from the repository root using Java source-file mode. */
public class RunA3Checks {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: java tests/RunA3Checks.java dataset.csv Burn.burn");
        }
        Path csv = Path.of(args[0]).toRealPath();
        Path approved = Path.of(args[1]).toRealPath();
        Path work = Files.createTempDirectory("burn-a3-");
        try {
            Path classes = Files.createDirectory(work.resolve("classes"));
            compile(classes);
            for (String name : List.of("LoaderCheck", "PartitionCheck", "PredictionCheck",
                    "ModelPersistenceCheck", "TreeOracleCheck", "ComputationalCases",
                    "ComparisonWorkflowCheck", "PlanSearchCheck", "PlanningWorkflowCheck",
                    "PlanBoundariesCheck", "TrainingWorkflowCheck", "SupersededPredictionCheck",
                    "ScreenCases")) {
                run(classes, name);
            }
            run(classes, "DesktopCheck", approved.toString());
            run(classes, "EmptyComparisonCheck", approved.toString());
            Path target = Files.copy(approved, work.resolve("publication.burn"));
            run(classes, "PredictProfile", "--save", csv.toString(), target.toString());
            run(classes, "PublicationCheck", csv.toString(), target.toString());
            System.out.println("All automated check programs exited successfully.");
        } finally {
            List<Path> paths;
            try (var files = Files.walk(work)) {
                paths = files.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path path : paths) Files.delete(path);
        }
    }

    private static void compile(Path classes) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("Install a Java 21 JDK to run the checks.");
        var args = new ArrayList<>(List.of("-encoding", "UTF-8", "-d", classes.toString()));
        for (String directory : List.of("code/burn", "tests/burn")) {
            try (var sources = Files.newDirectoryStream(Path.of(directory), "*.java")) {
                for (Path source : sources) args.add(source.toString());
            }
        }
        if (compiler.run(null, null, null, args.toArray(String[]::new)) != 0) {
            throw new IllegalStateException("Java compilation failed.");
        }
        try (var images = Files.newDirectoryStream(Path.of("code/burn"), "*.png")) {
            for (Path image : images) Files.copy(image, classes.resolve("burn").resolve(image.getFileName()));
        }
    }

    private static void run(Path classes, String name, String... args) throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        var command = new ArrayList<>(List.of(java, "-ea", "-Xmx2g", "-Djava.awt.headless=true",
                "-cp", classes.toString(), "burn." + name));
        command.addAll(List.of(args));
        System.out.println("Running " + name);
        int status = new ProcessBuilder(command).inheritIO().start().waitFor();
        if (status != 0) throw new IllegalStateException(name + " exited with status " + status);
    }
}
