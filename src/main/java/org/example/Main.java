package org.example;

import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Main {
    public static void main(String[] args) {
        try {
            run(args);
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }

    static void run(String[] args) throws IOException {
        if (args.length < 1 || args.length > 3) {
            throw new IllegalArgumentException("Usage: <input.jar> [output.json] [asm|jdk]");
        }
        Path input = Path.of(args[0]);
        Path output = Path.of(args.length >= 2 ? args[1] : "report.json");
        String api = args.length == 3 ? args[2] : "asm";
        if (!Files.isRegularFile(input)) throw new IOException("Cannot open " + input);
        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Output would overwrite the input JAR");
        }
        var report = Analyzer.analyze(input, api);
        if (output.getParent() != null) Files.createDirectories(output.getParent());
        var gson = new GsonBuilder().setPrettyPrinting().create();
        try (var writer = Files.newBufferedWriter(output)) {
            gson.toJson(report, writer);
        }
        for (var entry : report.classes().entrySet()) {
            System.out.println(entry.getKey() + " " + entry.getValue());
        }
        System.out.println("Classes: " + report.classCount() + ", maximum depth: " + report.maxDepth());
        System.out.println("Average depth: " + report.averageDepth() + ", fields: " + report.averageFields()
                + ", overrides: " + report.averageOverrides());
        System.out.println("Project " + report.abc());
        System.out.println("Report: " + output);
    }
}
