"""Restore packed audit snapshots locally. Uses only Python's standard library."""
import gzip
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def verify(path, expected_hash, expected_size=None):
    data = path.read_bytes()
    if expected_size is not None and len(data) != expected_size:
        raise SystemExit(f"Size mismatch: {path}")
    if hashlib.sha256(data).hexdigest() != expected_hash:
        raise SystemExit(f"SHA-256 mismatch: {path}")


def main():
    manifest = json.loads((ROOT / "packed-files.json").read_text())
    for relative, record in manifest.items():
        destination = ROOT / relative
        if not destination.is_file():
            archive = b"".join((ROOT / part).read_bytes() for part in record["parts"])
            original = gzip.decompress(archive)
            if len(original) != record["bytes"] or hashlib.sha256(original).hexdigest() != record["sha256"]:
                raise SystemExit(f"Invalid packed bytes: {relative}")
            destination.parent.mkdir(parents=True, exist_ok=True)
            with destination.open("xb") as output:
                output.write(original)
        verify(destination, record["sha256"], record["bytes"])

    # The original release manifests remain intact. Only the live Wrangler
    # configuration is excluded and replaced by an unbound example.
    for version in ("v1.5.2", "v1.5.3"):
        release = ROOT / version
        for entry in (release / "SHA256SUMS.txt").read_text().splitlines():
            digest, filename = entry.split(maxsplit=1)
            if filename != "candidate/wrangler.toml":
                verify(release / filename, digest)
    print(f"Restored and verified {len(manifest)} packed files and both release manifests.")


if __name__ == "__main__":
    main()
