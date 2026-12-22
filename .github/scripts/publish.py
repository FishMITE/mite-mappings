"""Publish the verified, classifier-only mapping pair without rebuilding it."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request

RELEASES = "https://maven.limingzxc.top/repository/maven-releases/"
GAME = "MITE-196"


def artifacts(version):
    if not re.fullmatch(r"MITE-196\+build\.[1-9][0-9]*", version):
        raise ValueError(f"Invalid Yarn release {version}")
    for module, release in (("intermediary", GAME), ("yarn", version)):
        base = f"org/moddedmite/{module}/{release}/{module}-{release}"
        yield base + ".pom", base + "-v2.jar"


def verify(stage, pairs):
    paths = sorted(path for pair in pairs for path in pair)
    actual = {p.relative_to(stage).as_posix() for p in stage.rglob("*") if not p.is_dir()}
    if actual != set(paths) | {"SHA256SUMS"} or any(p.is_symlink() for p in stage.rglob("*")):
        raise ValueError("Expected exactly the two v2 JARs, two POMs and SHA256SUMS")
    contents = {path: (stage / path).read_bytes() for path in paths}
    sums = "".join(f"{hashlib.sha256(data).hexdigest()}  {path}\n" for path, data in contents.items())
    if (stage / "SHA256SUMS").read_text(encoding="utf-8") != sums:
        raise ValueError("Staged mappings do not match SHA256SUMS")
    return contents


def read_existing(repo, path):
    if isinstance(repo, Path):
        try:
            return (repo / path).read_bytes()
        except FileNotFoundError:
            return None
    try:
        with urllib.request.urlopen(repo + urllib.parse.quote(path), timeout=30) as response:
            if response.status != 200:
                raise RuntimeError(f"Unexpected HTTP {response.status} for {path}")
            return response.read()
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise
        return None


def needed(repo, pair, contents):
    existing = [read_existing(repo, path) for path in pair]
    if all(data is None for data in existing):
        return True
    if existing != [contents[path] for path in pair]:
        raise ValueError(f"Refusing to overwrite a changed or incomplete release: {pair[0]}")
    return False


def deploy(stage, version, repo):
    pairs = list(artifacts(version))
    contents = verify(stage, pairs)
    # Check both modules before the first write. A Yarn-only release reuses the fixed MCP mapping.
    pending = [pair for pair in pairs if needed(repo, pair, contents)]
    url = repo.as_uri() if isinstance(repo, Path) else repo
    for pom, jar in pending:
        print(f"Publishing {jar}", flush=True)
        subprocess.run([
            "mvn", "-B", "-ntp", "org.apache.maven.plugins:maven-deploy-plugin:3.1.4:deploy-file",
            "-DrepositoryId=moddedmite", f"-Durl={url}", "-Dpackaging=pom",
            f"-Dfile={stage / pom}", f"-DpomFile={stage / pom}",
            f"-Dfiles={stage / jar}", "-Dclassifiers=v2", "-Dtypes=jar",
        ], check=True)
        if needed(repo, (pom, jar), contents):
            raise RuntimeError(f"Cannot read back {jar}")
    print(f"Verified {version}: {len(pending)} published, {len(pairs) - len(pending)} unchanged")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version")
    parser.add_argument("--stage", type=Path, default=Path("build/distributions"))
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--local-repository", type=Path)
    mode.add_argument("--publish", action="store_true")
    args = parser.parse_args()
    if args.publish:
        if (os.environ.get("GITHUB_EVENT_NAME") != "workflow_dispatch"
                or os.environ.get("GITHUB_REF") != "refs/tags/" + args.version):
            parser.error("Run the manual release workflow on the matching Yarn tag")
        if not all(os.environ.get(key) for key in ("MAVEN_USERNAME", "MAVEN_PASSWORD")):
            parser.error("Missing ModdedMITE release credentials")
    deploy(args.stage.resolve(), args.version, RELEASES if args.publish else args.local_repository.resolve())
