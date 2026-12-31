#!/usr/bin/env python3
"""Validate/package the release set. Upload only with explicit --apply and credentials."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import urllib.error
import urllib.request
import uuid
import xml.etree.ElementTree as ET
import zipfile

GROUP = "com.lesofn.archforge"
ARTIFACTS = (
    "archforge-dependencies", "archforge-common-base", "archforge-common-error",
    "archforge-common-jpa", "archforge-infrastructure", "archforge-admin-user",
    "archforge-meta-runtime", "archforge-cache-starter", "archforge-lock-starter",
    "archforge-redisson-starter", "archforge-trace-starter", "archforge-request-log-starter",
)
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def release_files(repository, version, require_signatures=False):
    if not re.fullmatch(r"\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?", version) or "SNAPSHOT" in version:
        raise ValueError("A non-SNAPSHOT SemVer release version is required")
    result = []
    for artifact in ARTIFACTS:
        directory = repository / GROUP.replace(".", "/") / artifact / version
        stem = f"{artifact}-{version}"
        required = [directory / f"{stem}.pom"]
        if artifact != "archforge-dependencies":
            required += [directory / f"{stem}{suffix}.jar" for suffix in ("", "-sources", "-javadoc")]
        for path in required:
            if not path.is_file():
                raise ValueError(f"Missing release artifact: {path}")
            if path.suffix == ".jar" and not zipfile.is_zipfile(path):
                raise ValueError(f"Not a readable jar: {path}")
        pom = ET.parse(required[0]).getroot()
        for tag, expected in (("groupId", GROUP), ("artifactId", artifact), ("version", version)):
            if pom.findtext(f"m:{tag}", namespaces=NS) != expected:
                raise ValueError(f"{artifact}: wrong {tag}")
        for tag in ("name", "description", "url", "licenses/license/name", "licenses/license/url",
                    "developers/developer/id", "developers/developer/name", "scm/url", "scm/connection"):
            xpath = "/".join(f"m:{part}" for part in tag.split("/"))
            if not (pom.findtext(xpath, namespaces=NS) or "").strip():
                raise ValueError(f"{artifact}: Central metadata lacks {tag}")
        for dependency in pom.findall(".//m:dependency", NS):
            if dependency.findtext("m:groupId", namespaces=NS) == GROUP:
                target = dependency.findtext("m:artifactId", namespaces=NS)
                if target not in ARTIFACTS or dependency.findtext("m:version", namespaces=NS) != version:
                    raise ValueError(f"{artifact}: unpublished platform dependency {target}")
        payloads = sorted(p for p in directory.iterdir() if p.suffix in (".pom", ".jar", ".module"))
        for path in payloads:
            result.append(path)
            signature = path.with_name(path.name + ".asc")
            if require_signatures and not signature.is_file():
                raise ValueError(f"Missing release signature: {signature}")
            if signature.is_file():
                if "BEGIN PGP SIGNATURE" not in signature.read_text():
                    raise ValueError(f"Invalid signature envelope: {signature}")
                result.append(signature)
    return result


def bundle(repository, version, output, require_signatures=False):
    files = release_files(repository, version, require_signatures)
    output.parent.mkdir(parents=True, exist_ok=True)
    # Stable order and timestamps make local preparation reproducible.
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as archive:
        for path in files:
            name = path.relative_to(repository).as_posix()
            data = path.read_bytes()
            archive.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), data)
            for algorithm in ("md5", "sha1", "sha256", "sha512"):
                digest = hashlib.new(algorithm, data, usedforsecurity=False).hexdigest()
                archive.writestr(zipfile.ZipInfo(f"{name}.{algorithm}", (2026, 1, 1, 0, 0, 0)), digest + "\n")
    signed = all(path.with_name(path.name + ".asc") in files for path in files if path.suffix != ".asc")
    return {"version": version, "coordinates": len(ARTIFACTS), "files": len(files),
            "signed": signed, "bundle": str(output), "mode": "prepare"}


def upload(output):
    username, password = os.environ.get("CENTRAL_USERNAME"), os.environ.get("CENTRAL_PASSWORD")
    if not username or not password:
        raise ValueError("--apply requires CENTRAL_USERNAME and CENTRAL_PASSWORD")
    boundary = f"archforge-{uuid.uuid4().hex}"
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"bundle\"; filename=\"central.zip\"\r\n"
            "Content-Type: application/zip\r\n\r\n").encode() + output.read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    token = base64.b64encode(f"{username}:{password}".encode()).decode()
    request = urllib.request.Request(
        "https://central.sonatype.com/api/v1/publisher/upload?publishingType=USER_MANAGED", data=body,
        headers={"Authorization": f"Bearer {token}", "Content-Type": f"multipart/form-data; boundary={boundary}"})
    with urllib.request.urlopen(request, timeout=300) as response:
        return response.read().decode().strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", type=Path, default=Path("build/release-repository"))
    parser.add_argument("--version", required=True)
    parser.add_argument("--output", type=Path, default=Path("build/release/central.zip"))
    parser.add_argument("--require-signatures", action="store_true")
    parser.add_argument("--apply", action="store_true", help="Upload for owner-managed Portal publication")
    args = parser.parse_args()
    try:
        if args.apply and not all(os.environ.get(name) for name in ("CENTRAL_USERNAME", "CENTRAL_PASSWORD")):
            raise ValueError("--apply requires CENTRAL_USERNAME and CENTRAL_PASSWORD")
        report = bundle(args.repository, args.version, args.output, args.require_signatures or args.apply)
        if args.apply:
            report.update(mode="uploaded-for-owner-publication", deployment=upload(args.output))
        print(json.dumps(report, indent=2))
        return 0
    except (ValueError, OSError, ET.ParseError, urllib.error.URLError) as error:
        print(f"Central preparation failed: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
