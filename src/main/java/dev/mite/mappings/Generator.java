package dev.mite.mappings;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class Generator {
    private static final String PREFIX = "net/minecraft/";
    private final List<String> report = new ArrayList<>();
    private final Tiny intermediary = new Tiny();
    private final Tiny named = new Tiny();

    public static void main(String[] args) throws IOException {
        new Generator().generate(Path.of(args[0]), Path.of(args[1]), "-".equals(args[2]) ? null : Path.of(args[2]),
                Path.of(args[3]), Path.of(args[4]));
    }

    private void generate(Path inputs, Path original, Path reference, Path out, Path tmp) throws IOException {
        Files.createDirectories(tmp);
        Files.createDirectories(out);
        Path rules = inputs.resolve("mcp.tiny");
        var mcp = Tiny.read(rules, "official", "named");
        var yarn = Tiny.read(inputs.resolve("yarn_mite_fix.tiny"), "official", "named");
        var bridge = Tiny.read(inputs.resolve("mcpToyarn.tiny"), "mcp", "yarn");
        var game = Game.read(original);
        Path derived = tmp.resolve("derived.jar");
        Path snapshot = reference == null ? tmp.resolve("reference.jar") : derived;
        var resolved = game.remap(original, rules, "official", "named", snapshot);
        if (reference == null) reference = snapshot;
        var runtime = Game.read(reference);
        if (!reference.equals(snapshot)) runtime.verify(Game.read(snapshot), "FishLoader MCP");
        merge(game, mcp, yarn, bridge, resolved);
        applyOverrides(Tiny.read(inputs.resolve("overrides.tiny"), "intermediary", "named"), runtime);
        Files.write(out.resolve("audit.tsv"), report);

        Path first = tmp.resolve("intermediary.tiny");
        Path second = tmp.resolve("yarn.tiny");
        intermediary.write(first, "official", "intermediary");
        named.write(second, "intermediary", "named");
        game.remap(original, first, "official", "intermediary", derived);
        runtime.verify(Game.read(derived), "Intermediary");
        Path dev = tmp.resolve("named.jar");
        var effective = runtime.remap(reference, second, "intermediary", "named", dev);
        var development = Game.read(dev);
        // Include propagated overrides explicitly, making the reverse map self-contained.
        for (var group : runtime.classes().values()) {
            for (var key : group) {
                String target = effective.get(key).name();
                if (!target.equals(key.name())) Tiny.add(named.members, key, target);
            }
        }
        named.write(second, "intermediary", "named");
        runtime.remap(reference, second, "intermediary", "named", derived);
        development.verify(Game.read(derived), "Yarn");
        development.remap(dev, second, "named", "intermediary", derived);
        runtime.verify(Game.read(derived), "Round trip");
        // Package changes apply only to named classes. Member descriptors use intermediary owners.
        var targets = new HashMap<String, String>();
        for (String line : Files.readAllLines(inputs.resolve("mcp-packages.tsv"))) {
            String[] row = line.split("\t");
            if (row.length != 2 && row.length != 3) throw new IOException("Invalid MCP package row: " + line);
            String simpleName = row.length == 3 ? row[2] : row[0];
            Tiny.add(targets, row[0], row[1] + "/" + simpleName);
        }
        var mcpDev = new Tiny();
        for (String owner : intermediary.classes.values()) {
            String name = owner.substring(owner.lastIndexOf('/') + 1);
            String target = Objects.requireNonNull(targets.get(name), "Missing MCP package for " + owner);
            Tiny.add(mcpDev.classes, owner, target);
        }
        for (var key : intermediary.members.keySet()) {
            var member = resolved.get(key);
            Tiny.add(mcpDev.members, member, member.name());
        }
        Path direct = tmp.resolve("mcp-dev.tiny");
        mcpDev.write(direct, "intermediary", "named");
        Path packaged = tmp.resolve("mcp-dev.jar");
        runtime.remap(reference, direct, "intermediary", "named", packaged);
        Game.read(packaged).remap(packaged, direct, "named", "intermediary", derived);
        runtime.verify(Game.read(derived), "MCP development");
        Path merged = tmp.resolve("merged.tiny");
        writeMerged(merged, game, resolved);
        game.remap(original, merged, "official", "named", derived);
        development.verify(Game.read(derived), "Direct official -> named");
        for (var file : List.of(first, second, merged, direct)) {
            Files.copy(file, out.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }
        System.out.println("Round trip passed: " + runtime.classes().size() + " classes, "
                + resolved.size() + " declared members, " + named.members.size() + " Yarn entries");
    }

    // A direct official -> named pass must agree with the two-step route through MCP.
    private void writeMerged(Path output, Game game, Map<Member, Member> resolved) throws IOException {
        var lines = new ArrayList<String>();
        lines.add("tiny\t2\t0\tofficial\tintermediary\tnamed");
        game.classes().forEach((owner, keys) -> {
            String full = intermediary.classes.get(owner);
            lines.add(String.join("\t", "c", owner, full, named.classes.get(full)));
            lines.addAll(named.metadata.getOrDefault(full, List.of()));
            for (var key : keys) {
                var actual = resolved.get(key);
                if (!intermediary.members.containsKey(key) && !named.members.containsKey(actual)) continue;
                lines.add(String.join("\t", "", key.kind(), key.desc(), key.name(), actual.name(),
                        named.members.getOrDefault(actual, actual.name())));
                for (String line : named.metadata.getOrDefault(actual, List.of())) {
                    if (line.startsWith("\t\tp\t")) {
                        int last = line.lastIndexOf('\t');
                        line = line.substring(0, last) + "\t" + line.substring(last);
                    }
                    lines.add(line);
                }
            }
        });
        Files.writeString(output, String.join("\n", lines) + "\n");
    }

    private void applyOverrides(Tiny overrides, Game runtime) {
        overrides.classes.forEach((k, v) -> {
            if (!v.equals(named.classes.get(k))) throw new IllegalArgumentException("Stale override owner " + k);
        });
        overrides.members.forEach((k, v) -> {
            if (!runtime.classes().get(k.owner()).contains(k)) throw new IllegalArgumentException("Stale override " + k);
            record("override", k, named.members.put(k, v) + " -> " + v);
        });
    }

    private void merge(Game game, Tiny mcp, Tiny yarn, Tiny bridge, Map<Member, Member> resolved) {
        report.add("reason\tkey\tvalue");
        var bridgeKeys = new HashSet<Member>();
        var originalNames = new HashMap<Member, String>();
        mcp.members.forEach((k, v) -> Tiny.add(originalNames, new Member(k.owner(), k.kind(), k.desc(), v), k.name()));
        for (var entry : game.classes().entrySet()) {
            String owner = entry.getKey();
            String full = Objects.requireNonNull(mcp.classes.get(owner), owner);
            String shortName = full.startsWith(PREFIX) ? full.substring(PREFIX.length()) : full;
            String target = yarn.classes.getOrDefault(owner, bridge.classes.getOrDefault(shortName, full));
            Tiny.add(intermediary.classes, owner, full);
            Tiny.add(named.classes, full, target);
            if (!yarn.classes.containsKey(owner)) record("class-fallback", owner, target);
            copyDocs(yarn, owner, full);
            for (Member key : entry.getValue()) {
                Member actual = resolved.get(key);
                if (!full.equals(actual.owner())) throw new IllegalStateException("Wrong owner " + key);
                if (!actual.name().equals(key.name())) Tiny.add(intermediary.members, key, actual.name());

                // mcpToyarn uses short MCP owners and names but official JVM descriptors.
                Member mixed = new Member(shortName, key.kind(), key.desc(), actual.name());
                String alternate = bridge.members.get(mixed);
                if (alternate != null) bridgeKeys.add(mixed);
                String chosen = yarn.members.get(key);
                if (chosen != null && alternate != null && !chosen.equals(alternate)) {
                    record("prefer-yarn", key, alternate + " -> " + chosen);
                }
                if (chosen == null && alternate != null && !alternate.equals(originalNames.getOrDefault(
                        new Member(owner, key.kind(), key.desc(), actual.name()), key.name()))) {
                    chosen = alternate;
                    if (!chosen.equals(actual.name())) record("bridge", key, chosen);
                }
                // Do not pin an unmapped override: inherit the name from the declared parent.
                if (chosen != null && !chosen.equals(actual.name())) Tiny.add(named.members, actual, chosen);
                copyDocs(yarn, key, actual);
            }
        }
        for (var source : List.of(mcp, yarn)) {
            String type = source == mcp ? "mcp" : "yarn";
            source.classes.forEach((k, v) -> {
                if (!game.classes().containsKey(k)) record(type + "-absent-class", k, v);
            });
            source.members.forEach((k, v) -> {
                if (!resolved.containsKey(k)) record(type + "-undeclared", k, v);
            });
        }
        bridge.members.forEach((k, v) -> {
            if (!bridgeKeys.contains(k)) record("bridge-unused", k, v);
        });
    }

    private void copyDocs(Tiny source, Object key, Object actual) {
        if (source.metadata.containsKey(key)) {
            named.metadata.put(actual, source.metadata.get(key));
            if (actual instanceof Member member) named.members.putIfAbsent(member, member.name());
        }
    }

    private void record(String reason, Object key, String value) {
        report.add(reason + "\t" + key + "\t" + value);
    }
}
