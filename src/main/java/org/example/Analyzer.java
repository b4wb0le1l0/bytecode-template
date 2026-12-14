package org.example;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;

import static org.objectweb.asm.Opcodes.*;

class Analyzer {
    record ABC(long a, long b, long c, double value) {
        ABC(long a, long b, long c) {
            this(a, b, c, Math.sqrt((double) a * a + (double) b * b + (double) c * c));
        }
    }

    record Metrics(int depth, int fields, int overrides, ABC abc) {}
    record Report(int classCount, int maxDepth, double averageDepth, double averageFields,
                  double averageOverrides, ABC abc, Map<String, Metrics> classes) {}

    private final Map<String, Bytecode> types = new HashMap<>();

    static Report analyze(Path path, String api) throws IOException {
        if (!api.equals("asm") && !api.equals("jdk")) {
            throw new IllegalArgumentException("Expected asm or jdk");
        }
        Analyzer analyzer = new Analyzer();
        try (JarFile jar = new JarFile(path.toFile())) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.startsWith("META-INF/versions/")) continue;
                String file = name.substring(name.lastIndexOf('/') + 1);
                if (file.equals("module-info.class") || file.equals("package-info.class")) continue;
                try (var input = jar.getInputStream(entry)) {
                    byte[] bytes = input.readAllBytes();
                    Bytecode type = api.equals("asm") ? Bytecode.asm(bytes) : Bytecode.jdk(bytes);
                    analyzer.types.putIfAbsent(type.name, type);
                } catch (RuntimeException e) {
                    throw new IOException("Cannot parse " + name + " (" + e + ")", e);
                }
            }
        }
        return analyzer.report();
    }

    private int depth(Bytecode type) throws IOException {
        int depth = 0;
        while (types.containsKey(type.parent)) {
            type = types.get(type.parent);
            depth++;
            if (depth >= types.size()) throw new IOException("Inheritance cycle at " + type.name);
        }
        return depth;
    }

    private int overrides(Bytecode type) {
        Set<String> inherited = new HashSet<>();
        Set<String> visited = new HashSet<>();
        List<String> parents = new ArrayList<>(type.interfaces);
        parents.add(type.parent);
        for (int i = 0; i < parents.size(); i++) {
            Bytecode parent = types.get(parents.get(i));
            if (parent == null || !visited.add(parent.name)) continue;
            parents.add(parent.parent);
            parents.addAll(parent.interfaces);
            for (var method : parent.methods) {
                int access = method.access();
                if ((access & ACC_FINAL) != 0) continue;
                if ((access & (ACC_PUBLIC | ACC_PROTECTED)) != 0
                        || packageName(type.name).equals(packageName(parent.name))) {
                    inherited.add(method.signature());
                }
            }
        }
        int count = 0;
        for (var method : type.methods) {
            if (inherited.contains(method.signature())) count++;
        }
        return count;
    }

    private String packageName(String name) {
        return name.substring(0, name.lastIndexOf('/') + 1);
    }

    private Report report() throws IOException {
        Map<String, Metrics> classes = new TreeMap<>();
        long a = 0, b = 0, c = 0;
        long depths = 0, fields = 0, methods = 0;
        int maxDepth = 0;
        for (Bytecode type : types.values()) {
            if (type.isInterface) continue;
            int depth = depth(type);
            int overrides = overrides(type);
            classes.put(type.name.replace('/', '.'), new Metrics(depth, type.fields, overrides,
                    new ABC(type.a, type.b, type.c)));
            maxDepth = Math.max(maxDepth, depth);
            depths += depth;
            fields += type.fields;
            methods += overrides;
            a += type.a;
            b += type.b;
            c += type.c;
        }
        double divisor = Math.max(1, classes.size());
        return new Report(classes.size(), maxDepth, depths / divisor, fields / divisor,
                methods / divisor, new ABC(a, b, c), classes);
    }
}
