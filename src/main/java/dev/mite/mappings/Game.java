package dev.mite.mappings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import net.fabricmc.tinyremapper.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.Remapper;

// One entry per declared JVM member. Include constructors so Yarn argument names survive.
record Member(String owner, String kind, String desc, String name) {
    Member map(Remapper remapper) {
        boolean method = kind.equals("m");
        return new Member(remapper.mapType(owner), kind,
                method ? remapper.mapMethodDesc(desc) : remapper.mapDesc(desc),
                method ? remapper.mapMethodName(owner, name, desc) : remapper.mapFieldName(owner, name, desc));
    }
}

record Game(SortedMap<String, List<Member>> classes, Map<Member, List<Member>> references) {
    static Game read(Path jar) throws IOException {
        var references = new HashMap<Member, List<Member>>();
        var classes = new TreeMap<String, List<Member>>();
        try (var file = new JarFile(jar.toFile())) {
            for (var entry : Collections.list(file.entries())) {
                if (!entry.getName().endsWith(".class")) continue;
                var reader = new ClassReader(file.getInputStream(entry));
                String owner = reader.getClassName();
                var members = new ArrayList<Member>();
                if (classes.put(owner, members) != null) throw new IOException("Duplicate class " + owner);
                reader.accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public MethodVisitor visitMethod(int flags, String name, String desc, String sig, String[] exceptions) {
                        var method = new Member(owner, "m", desc, name);
                        members.add(method);
                        var calls = new ArrayList<Member>();
                        references.put(method, calls);
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override public void visitMethodInsn(int opcode, String type, String n, String d, boolean itf) {
                                calls.add(new Member(type, "m", d, n));
                            }
                            @Override public void visitFieldInsn(int opcode, String type, String n, String d) {
                                calls.add(new Member(type, "f", d, n));
                            }
                        };
                    }
                    @Override public FieldVisitor visitField(int flags, String name, String desc, String sig, Object value) {
                        members.add(new Member(owner, "f", desc, name));
                        return null;
                    }
                }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if (new HashSet<>(members).size() != members.size()) throw new IOException("Duplicate member in " + owner);
            }
        }
        if (classes.isEmpty()) throw new IOException("Empty game " + jar);
        return new Game(classes, references);
    }

    void verify(Game other, String stage) {
        if (!classes.keySet().equals(other.classes.keySet())) throw new IllegalStateException(stage + ": class set differs");
        classes.forEach((owner, expected) -> {
            var actual = new HashSet<>(other.classes.get(owner));
            for (Member member : expected) {
                if (!actual.remove(member)) throw new IllegalStateException(stage + ": missing " + member);
            }
            if (!actual.isEmpty()) throw new IllegalStateException(stage + ": unexpected " + actual);
        });
        references.forEach((method, calls) -> {
            var mapped = other.references.get(method);
            if (!calls.equals(mapped)) {
                for (int i = 0; i < Math.min(calls.size(), mapped.size()); i++) {
                    if (!calls.get(i).equals(mapped.get(i))) {
                        throw new IllegalStateException(stage + ": " + method + " references " + calls.get(i) + " vs " + mapped.get(i));
                    }
                }
                throw new IllegalStateException(stage + ": changed reference count in " + method);
            }
        });
    }

    // Resolve inherited names using the same remapper as FishLoader. Never infer by jar entry order.
    Map<Member, Member> remap(Path input, Path rules, String from, String to, Path output) throws IOException {
        var tr = TinyRemapper.newRemapper().withMappings(TinyUtils.createTinyMappingProvider(rules, from, to))
                .threads(4).build();
        try {
            tr.readInputs(input);
            java.nio.file.Files.deleteIfExists(output);
            try (var writer = new OutputConsumerPath.Builder(output).build()) {
                tr.apply(writer);
            }
            var result = new HashMap<Member, Member>();
            var mapper = tr.getEnvironment().getRemapper();
            for (var group : classes.values()) {
                for (var member : group) result.put(member, member.map(mapper));
            }
            return result;
        } finally {
            tr.finish();
        }
    }
}
