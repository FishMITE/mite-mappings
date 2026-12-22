"""Add MCP 8.11 documentation and parameter names to a local MITE Tiny v2 layer."""
import argparse
import csv
import re
from pathlib import Path


def rows(path):
    with path.open(encoding="latin1", newline="") as stream:
        yield from csv.DictReader(stream)


def metadata(conf):
    names = {r["searge"]: r for file in ("methods.csv", "fields.csv")
             for r in rows(conf / file)}
    params = {r["param"]: r["name"] for r in rows(conf / "params.csv")}
    slots = {}
    for line in (conf / "joined.exc").read_text(encoding="latin1").splitlines():
        key, _, args = line.partition("=")
        slots[key] = args.partition("|")[2].split(",")
    result = {}
    for line in (conf / "client.srg").read_text().splitlines():
        parts = line.split()
        if not parts or parts[0] not in ("MD:", "FD:"):
            continue
        method = parts[0] == "MD:"
        owner, srg = parts[2 + method].rsplit("/", 1)
        if srg not in names:
            continue
        row = names[srg]
        extra = []
        if row["desc"]:
            desc = row["desc"].replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t").replace("\r", "\\r")
            extra.append("\t\tc\t" + desc)
        if method:
            for param in slots.get(owner + "." + srg + parts[4], []):
                match = re.fullmatch(r"p_\d+_(\d+)_", param)
                if match and param in params:
                    extra.append(f"\t\tp\t{match[1]}\t\t{params[param]}")
        result[parts[1], parts[2] if method else "", row["name"]] = extra
    return result


def convert(conf, directory):
    data = metadata(conf)
    source = (directory / "merged.tiny").read_text().splitlines()
    if source[0] != "tiny\t2\t0\tofficial\tintermediary\tnamed":
        raise ValueError("Expected MITE merged.tiny")
    targets = {}
    for line in (directory / "mcp-dev.tiny").read_text().splitlines():
        if line.startswith("c\t"):
            _, src, dst = line.split("\t")
            targets[src] = dst
    classes = {}
    for line in source:
        if line.startswith("c\t"):
            _, obf, mcp, _ = line.split("\t")
            classes[obf] = mcp
    output = ["tiny\t2\t0\tintermediary\tnamed"]
    for line in source:
        p = line.split("\t")
        if p[0] == "c":
            owner = p[1]
            output.append(f"c\t{p[2]}\t{targets[p[2]]}")
        elif p[1] in ("f", "m"):
            _, kind, desc, obf, name, _ = p
            mapped = re.sub(r"L([^;]+);", lambda m: "L" + classes.get(m[1], m[1]) + ";", desc)
            output.append(f"\t{kind}\t{mapped}\t{name}\t{name}")
            output.extend(data.get((owner + "/" + obf, desc if kind == "m" else "", name), []))
    if not any(s.startswith("\t\tc\t") for s in output):
        raise ValueError("No MCP documentation matched the MITE mappings")
    (directory / "mcp811.tiny").write_text("\n".join(output) + "\n", encoding="utf8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("conf", type=Path)
    parser.add_argument("directory", type=Path, nargs="?", default=Path("build/mappings"))
    args = parser.parse_args()
    convert(args.conf, args.directory)
