package dev.mite.mappings;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

final class Tiny {
    final Map<String, String> classes = new LinkedHashMap<>();
    final Map<Member, String> members = new LinkedHashMap<>();
    final Map<Object, List<String>> metadata = new HashMap<>();

    // Input snapshots are two-column Tiny v2. Keep comments, argument slots and escaping intact.
    static Tiny read(Path path, String from, String to) throws IOException {
        var tiny = new Tiny();
        var lines = Files.readAllLines(path);
        if (!lines.getFirst().equals("tiny\t2\t0\t" + from + "\t" + to)) {
            throw new IOException("Unexpected namespaces in " + path);
        }
        String owner = null;
        Object current = null;
        for (var line : lines.subList(1, lines.size())) {
            String[] p = line.split("\t", -1);
            if (p.length == 3 && p[0].equals("c")) {
                current = owner = p[1];
                add(tiny.classes, owner, p[2]);
            } else if (p.length == 5 && p[0].isEmpty() && Set.of("m", "f").contains(p[1])) {
                var member = new Member(Objects.requireNonNull(owner), p[1], p[2], p[3]);
                current = member;
                add(tiny.members, member, p[4]);
            } else if (line.startsWith("\tc\t") || line.startsWith("\t\t")) {
                tiny.metadata.computeIfAbsent(Objects.requireNonNull(current), k -> new ArrayList<>()).add(line);
            } else {
                throw new IOException("Unexpected line in " + path + ": " + line);
            }
        }
        return tiny;
    }

    static <T> void add(Map<T, String> entries, T key, String value) {
        String prev = entries.putIfAbsent(key, value);
        if (value.isEmpty() || (prev != null && !prev.equals(value))) {
            throw new IllegalArgumentException("Conflicting mapping for " + key + ": " + prev + " / " + value);
        }
    }

    void write(Path dest, String from, String to) throws IOException {
        var lines = new ArrayList<String>();
        lines.add("tiny\t2\t0\t" + from + "\t" + to);
        Map<String, List<Member>> groups = new HashMap<>();
        for (var key : members.keySet()) groups.computeIfAbsent(key.owner(), k -> new ArrayList<>()).add(key);
        if (!classes.keySet().containsAll(groups.keySet())) throw new IOException("Missing owner in " + dest);
        if (new HashSet<>(classes.values()).size() != classes.size()) throw new IOException("Class collision in " + dest);
        classes.forEach((owner, name) -> {
            lines.add("c\t" + owner + "\t" + name);
            lines.addAll(metadata.getOrDefault(owner, List.of()));
            for (var key : groups.getOrDefault(owner, List.of())) {
                lines.add(String.join("\t", "", key.kind(), key.desc(), key.name(), members.get(key)));
                lines.addAll(metadata.getOrDefault(key, List.of()));
            }
        });
        Files.writeString(dest, String.join("\n", lines) + "\n");
        MappingReader.read(dest, new MemoryMappingTree());
    }
}
