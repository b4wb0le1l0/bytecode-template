package org.example;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class AnalyzerTest {
    @TempDir Path dir;

    interface Named {
        String name();
    }

    static abstract class Base implements Named {
        static int count;
        abstract Number value();
        private void hidden() {}
        static void reset() {}
    }

    static abstract class Middle extends Base {}

    static class Child extends Middle {
        int x;
        public String name() { return "test"; }
        Integer value() { return x; }
        int value(int n) { return n; }
        void hidden() {}
        static void reset() {}
    }

    enum Color { RED, BLUE }
    record Point(int x, int y) {}

    static class ExampleCode {
        static int calculate(int x) {
            int y = x;
            y++;
            if (y > 0) return Math.abs(y);
            return 0;
        }
    }

    private Path jar(Class<?>... classes) throws IOException {
        Path path = dir.resolve("input.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(path))) {
            for (var type : classes) {
                String name = type.getName().replace('.', '/') + ".class";
                out.putNextEntry(new JarEntry(name));
                try (var stream = type.getResourceAsStream("/" + name)) {
                    stream.transferTo(out);
                }
                out.closeEntry();
            }
        }
        return path;
    }

    @Test
    void hierarchyAndOverrides() throws IOException {
        Path input = jar(Child.class, Middle.class, Base.class, Named.class);
        var report = Analyzer.analyze(input, "asm");
        assertEquals(report, Analyzer.analyze(input, "jdk"));
        assertEquals(3, report.classCount());
        assertEquals(2, report.maxDepth());
        assertEquals(1, report.averageDepth());
        assertEquals(2.0 / 3, report.averageFields());
        assertEquals(2.0 / 3, report.averageOverrides());
        assertEquals(2, report.classes().get(Child.class.getName()).overrides());
    }

    @Test
    void missingParentAndGeneratedFields() throws IOException {
        var report = Analyzer.analyze(jar(Child.class, Color.class, Point.class), "jdk");
        assertEquals(0, report.maxDepth());
        assertEquals(0, report.averageOverrides());
        assertEquals(3, report.classes().get(Color.class.getName()).fields());
        assertEquals(2, report.classes().get(Point.class.getName()).fields());
    }

    @Test
    void countsConstructorAndIgnoresIncrement() throws IOException {
        Path input = jar(ExampleCode.class);
        for (String api : new String[]{"asm", "jdk"}) {
            var abc = Analyzer.analyze(input, api).abc();
            assertEquals(1, abc.a());
            assertEquals(2, abc.b());
            assertEquals(1, abc.c());
            assertEquals(Math.sqrt(6), abc.value());
        }
    }

    @Test
    void writesSampleReport() throws IOException {
        Path output = dir.resolve("reports/sample.json");
        Main.run(new String[]{"src/main/resources/sample.jar", output.toString()});
        var json = JsonParser.parseString(Files.readString(output)).getAsJsonObject();
        assertEquals(8, json.get("classCount").getAsInt());
        assertEquals(1, json.getAsJsonObject("classes").getAsJsonObject("P1").get("depth").getAsInt());
    }

    @Test
    void badInputAndOutput() throws IOException {
        Path input = jar();
        assertEquals(0, Analyzer.analyze(input, "asm").averageFields());
        assertThrows(IllegalArgumentException.class, () -> Main.run(new String[]{}));
        assertThrows(IOException.class, () -> Main.run(new String[]{input.toString(), input.toString()}));
        assertThrows(IOException.class, () -> Main.run(new String[]{input.toString(), dir.toString()}));
        Files.writeString(input, "broken");
        assertThrows(IOException.class, () -> Analyzer.analyze(input, "asm"));
    }

    public static class Demo {
        public static void main(String[] args) {
            if (args.length == 0) {
                System.out.println("Empty");
            } else {
                System.out.println("Has arguments");
            }
        }
    }

    @Test
    void agentTracksExecutedLines() throws Exception {
        Path output = dir.resolve("coverage.txt");
        String agent = System.getProperty("agent.jar");
        Path classes = Path.of(Demo.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var process = new ProcessBuilder(java, "-javaagent:" + agent + "=" + Demo.class.getName()
                + "," + output, "-cp", classes.toString(), Demo.class.getName()).inheritIO().start();
        assertEquals(0, process.waitFor());
        String result = Files.readString(output);
        assertTrue(result.contains(Demo.class.getName()));
        assertTrue(result.contains(" HIT"));
        assertTrue(result.contains(" MISS"));
    }
}
