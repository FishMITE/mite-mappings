"""Exercise the same deploy-file invocation as CI, using only a temporary file repository."""
from pathlib import Path
from shutil import copytree
import sys
from tempfile import TemporaryDirectory
from unittest.mock import patch

from publish import artifacts, deploy


def reject(stage, version, repo, message):
    with patch("publish.subprocess.run", side_effect=AssertionError("unexpected write")):
        try:
            deploy(stage, version, repo)
        except ValueError as error:
            if message not in str(error):
                raise
            return
    raise AssertionError(f"Expected failure: {message}")


def check(root, version):
    stage = copytree("build/distributions", root / "stage")
    repo = root / "repository"
    intermediary, yarn = artifacts(version)
    deploy(stage, version, repo)
    with patch("publish.subprocess.run", side_effect=AssertionError("unexpected redeploy")):
        deploy(stage, version, repo)

    # A new Yarn build only needs the second module.
    fixed = root / "with-intermediary"
    copytree(repo / "org/moddedmite/intermediary", fixed / "org/moddedmite/intermediary")
    deploy(stage, version, fixed)

    # A conflict on the second module must block writes to the first as well.
    conflict = root / "conflict"
    copytree(repo / "org/moddedmite/yarn", conflict / "org/moddedmite/yarn")
    (conflict / yarn[1]).write_bytes(b"conflicting release")
    reject(stage, version, conflict, "overwrite")
    (repo / intermediary[0]).unlink()
    reject(stage, version, repo, "incomplete")
    (stage / yarn[1]).write_bytes(b"tampered")
    reject(stage, version, fixed, "SHA256SUMS")
    (stage / "game.jar").touch()
    reject(stage, version, fixed, "exactly")
    print("Publication checks passed")


if __name__ == "__main__":
    with TemporaryDirectory(dir="build") as temp:
        check(Path(temp).resolve(), sys.argv[1])
