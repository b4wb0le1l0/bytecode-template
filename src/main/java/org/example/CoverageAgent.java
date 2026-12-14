package org.example;

import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.TreeMap;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.INVOKESTATIC;

public class CoverageAgent implements ClassFileTransformer {
    private static final Map<String, Map<Integer, Boolean>> lines = new TreeMap<>();
    private final String prefix;

    CoverageAgent(String prefix) {
        this.prefix = prefix.replace('.', '/');
    }

    public static void premain(String args, Instrumentation instrumentation) {
        String[] options = args == null ? new String[0] : args.split(",", 2);
        String prefix = options.length > 0 ? options[0] : "";
        Path output = Path.of(options.length == 2 ? options[1] : "coverage.txt");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> save(output)));
        instrumentation.addTransformer(new CoverageAgent(prefix));
    }

    private static synchronized void register(String name, int line) {
        lines.computeIfAbsent(name, key -> new TreeMap<>()).putIfAbsent(line, false);
    }

    public static synchronized void hit(String name, int line) {
        lines.get(name).put(line, true);
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> type,
                            ProtectionDomain domain, byte[] bytes) {
        if (loader == null || loader == ClassLoader.getPlatformClassLoader() || name == null
                || !name.startsWith(prefix) || name.startsWith("org/example/CoverageAgent")
                || name.startsWith("org/objectweb/asm/")) return null;

        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        String className = name.replace('/', '.');
        for (var method : node.methods) {
            for (var item : method.instructions.toArray()) {
                if (!(item instanceof LineNumberNode line)) continue;
                // Keep labels and stack frames before the first instruction.
                var next = item.getNext();
                while (next != null && next.getOpcode() < 0) next = next.getNext();
                if (next == null) continue;
                register(className, line.line);
                InsnList probe = new InsnList();
                probe.add(new LdcInsnNode(className));
                probe.add(new LdcInsnNode(line.line));
                probe.add(new MethodInsnNode(INVOKESTATIC, "org/example/CoverageAgent",
                        "hit", "(Ljava/lang/String;I)V", false));
                method.instructions.insertBefore(next, probe);
            }
        }
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static synchronized void save(Path output) {
        int total = 0, covered = 0;
        try (var writer = Files.newBufferedWriter(output)) {
            for (var entry : lines.entrySet()) {
                for (var line : entry.getValue().entrySet()) {
                    total++;
                    if (line.getValue()) covered++;
                    writer.write(entry.getKey() + " " + line.getKey()
                            + (line.getValue() ? " HIT" : " MISS"));
                    writer.newLine();
                }
            }
            writer.write("Covered: " + covered + "/" + total);
            writer.newLine();
        } catch (IOException e) {
            System.err.println("Cannot write coverage: " + e.getMessage());
        }
    }
}
