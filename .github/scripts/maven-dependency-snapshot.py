"""Convierte los árboles resueltos de un reactor Maven al formato de GitHub."""

import json
import os
import sys
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import quote, urlencode


def package_url(node):
    group, artifact, version = (
        quote(node[field], safe="") for field in ("groupId", "artifactId", "version")
    )
    qualifiers = {}
    if node.get("classifier"):
        qualifiers["classifier"] = node["classifier"]
    if node["type"] != "jar":
        qualifiers["type"] = node["type"]
    suffix = f"?{urlencode(qualifiers, quote_via=quote)}" if qualifiers else ""
    return f"pkg:maven/{group}/{artifact}@{version}{suffix}"


def resolved_dependencies(tree):
    resolved = {}

    def visit(node, relationship):
        url = package_url(node)
        dependency = resolved.setdefault(url, {
            "package_url": url,
            "relationship": relationship,
            "scope": "development",
            "dependencies": set(),
        })
        if relationship == "direct":
            dependency["relationship"] = "direct"
        if node["scope"] != "test":
            dependency["scope"] = "runtime"
        for child in node.get("children", []):
            dependency["dependencies"].add(visit(child, "indirect"))
        return url

    for child in tree.get("children", []):
        visit(child, "direct")
    for dependency in resolved.values():
        dependency["dependencies"] = sorted(dependency["dependencies"])
    return resolved


def main():
    reactor, destination = map(Path, sys.argv[1:])
    manifests = {}
    for report in sorted(reactor.glob("**/target/dependency-tree.json")):
        pom = report.parent.parent / "pom.xml"
        if not pom.is_file():
            continue
        resolved = resolved_dependencies(json.loads(report.read_text(encoding="utf-8")))
        if resolved:
            path = pom.as_posix()
            manifests[path] = {"name": path, "file": {"source_location": path}, "resolved": resolved}
    if not manifests:
        raise SystemExit(f"Sin dependencias Maven resueltas en {reactor}")

    snapshot = {
        "version": 0,
        "sha": os.environ["GITHUB_SHA"],
        "ref": os.environ["GITHUB_REF"],
        "job": {"correlator": f"axiz-maven-{reactor.name}", "id": os.environ["GITHUB_RUN_ID"]},
        "detector": {
            "name": "Maven Dependency Plugin",
            "version": "3.8.1",
            "url": "https://maven.apache.org/plugins/maven-dependency-plugin/",
        },
        "scanned": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "manifests": manifests,
    }
    destination.write_text(json.dumps(snapshot, separators=(",", ":")), encoding="utf-8")
    print(f"{reactor}: {len(manifests)} POM con dependencias resueltas")


if __name__ == "__main__":
    main()
