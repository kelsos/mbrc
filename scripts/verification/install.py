"""Install a reviewed local copy without changing permissions or existing tools."""

import os
import stat
import tempfile
from pathlib import Path

SOURCE = Path(__file__).resolve().parent


def install(root):
    if not (root / ".git").is_dir() or (root / ".git").is_symlink():
        raise ValueError("Run from the main checkout, not a linked worktree")
    dest = root / ".codex"
    for folder in (dest, dest / "verification"):
        folder.mkdir(mode=0o700, exist_ok=True)
        if (
            folder.resolve() != folder
            or folder.stat().st_uid != os.getuid()
            or folder.stat().st_mode & 0o022
        ):
            raise ValueError("Unsafe destination directory")
    copies = [
        (SOURCE / "guest.py", dest / "verification/guest.py", 0o400),
        (SOURCE.parent / "mbrc-check", dest / "mbrc-check", 0o500),
    ]
    verifier = dest / "verify"
    if verifier.is_symlink():
        raise ValueError("Refusing symlinked verifier")
    if verifier.exists():
        if not stat.S_ISREG(verifier.stat().st_mode) or not os.access(verifier, os.X_OK):
            raise ValueError("Existing verifier is not executable")
    else:
        copies.insert(0, (SOURCE / "verify", verifier, 0o500))
    for source, target, _ in copies:
        if source.is_symlink() or not source.is_file() or target.is_symlink() or target.exists():
            raise ValueError("Expected reviewed sources and unused installation paths")
    with tempfile.TemporaryDirectory(dir=dest) as stage:
        for source, target, mode in copies:
            temp = Path(stage) / target.name
            temp.write_bytes(source.read_bytes())
            temp.chmod(mode)
            os.link(temp, target)


if __name__ == "__main__":
    try:
        install(Path.cwd())
    except (ValueError, OSError) as exc:
        raise SystemExit(str(exc)) from None
    print("Local launcher installed. Existing verifier and approval rules preserved.")
