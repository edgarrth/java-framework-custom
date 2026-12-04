"""Comprueba que japicmp comparó cada JAR de la release anterior con el candidato."""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def published_jars(directory):
    pom = ET.parse(directory / "pom.xml")
    for module in pom.findall("{*}modules/{*}module"):
        yield from published_jars(directory / module.text)
    if (pom.findtext("{*}packaging", "jar") == "jar"
            and pom.findtext("{*}properties/{*}maven.deploy.skip") != "true"):
        yield pom.findtext("{*}artifactId"), directory


def verify(previous, baseline, candidate):
    current = dict(published_jars(Path.cwd()))
    expected = dict(published_jars(previous))
    if not expected:
        raise ValueError(f"El tag {baseline} no contiene JAR publicables")
    for artifact in sorted(expected):
        if artifact not in current:
            raise ValueError(f"Se eliminó el módulo publicado {artifact}")
        report = ET.parse(current[artifact] / "target/japicmp/api-compat.xml").getroot()
        old = Path(report.attrib["oldJar"]).name
        new = Path(report.attrib["newJar"]).name
        if old != f"{artifact}-{baseline}.jar" or new != f"{artifact}-{candidate}.jar":
            raise ValueError(f"Comparación inesperada para {artifact}: {old} frente a {new}")
    print(f"{len(expected)} JAR comparados con la release {baseline}")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), sys.argv[2], sys.argv[3])
