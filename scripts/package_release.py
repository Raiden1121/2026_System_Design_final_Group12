#!/usr/bin/env python3
"""Create a classroom delivery ZIP from an explicit, private-data-free allowlist."""

from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "release" / "SystemDesign-java-marketplace.zip"
EXACT_FILES = [
    ".gitignore",
    "Readme.md",
    "docs/api-contract.md",
    "docs/acceptance-2026-12-02.md",
    "frontend/.env.example",
    "frontend/index.html",
    "frontend/package.json",
    "frontend/package-lock.json",
    "frontend/vite.config.js",
    "frontend/eslint.config.js",
    "frontend/postcss.config.js",
    "frontend/tailwind.config.js",
    "backend/.env.example",
    "backend/README.md",
    "backend/pom.xml",
    "backend/mvnw",
    "backend/mvnw.cmd",
    "backend/docker-compose.yml",
    "backend/data/emission_factors.db",
    "scripts/build-release.sh",
    "scripts/package_release.py",
]
SOURCE_DIRS = [
    "frontend/src",
    "frontend/public",
    "backend/src",
    "backend/.mvn/wrapper",
]
JAR = ROOT / "backend/target/systemdesign-marketplace-0.1.0-SNAPSHOT.jar"


def source_files():
    files = [ROOT / name for name in EXACT_FILES]
    for directory in SOURCE_DIRS:
        files.extend(path for path in (ROOT / directory).rglob("*") if path.is_file())
    files.append(JAR)
    for path in files:
        if not path.is_file() or path.is_symlink():
            raise SystemExit(f"Required delivery file is missing or a symlink: {path}")
        relative = path.relative_to(ROOT)
        if any(part in {".env", "node_modules", "uploads", "release"} for part in relative.parts):
            raise SystemExit(f"Private or generated path reached the delivery list: {relative}")
    return sorted(set(files))


def verify_jar():
    with ZipFile(JAR) as jar:
        names = set(jar.namelist())
    required = {
        "BOOT-INF/classes/static/index.html",
        "BOOT-INF/classes/edu/ncu/systemdesign/MarketplaceApplication.class",
    }
    if not required <= names or not any(name.startswith("BOOT-INF/classes/static/assets/") for name in names):
        raise SystemExit("JAR does not contain the built React site; run frontend build first")


def main():
    verify_jar()
    files = source_files()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(OUTPUT, "w", compression=ZIP_DEFLATED, compresslevel=6) as archive:
        for path in files:
            relative = path.relative_to(ROOT)
            archive.write(path, "SystemDesign/" + relative.as_posix(),
                          compress_type=ZIP_STORED if path == JAR else ZIP_DEFLATED)
    with ZipFile(OUTPUT) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)) or any(
            "/node_modules/" in name or "/uploads/" in name or name.endswith("/.env")
            for name in names
        ):
            raise SystemExit("Delivery ZIP failed the private-file check")
    print(f"Created {OUTPUT} ({OUTPUT.stat().st_size:,} bytes, {len(files)} files)")


if __name__ == "__main__":
    main()
