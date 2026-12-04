"""Recuperación de publicaciones Maven parciales a partir del tag original."""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

VERSION = os.environ["VERSION"]
if VERSION not in {"2.0.0", "2.0.1"}:
    raise ValueError(f"Versión sin recuperación configurada: {VERSION}")
REGISTRY = "https://maven.pkg.github.com/edgarrth/java-framework-custom"
ORIGINAL = set(Path(__file__).with_name("original.txt").read_text().splitlines()) if VERSION == "2.0.0" else set()
TEMP = Path(os.environ["RUNNER_TEMP"])
STAGED = TEMP / "staged"
MW = Path("source/axiz-framework/mvnw").resolve()
AUTH = base64.b64encode(
    f"{os.environ['GITHUB_ACTOR']}:{os.environ['GITHUB_TOKEN']}".encode()
).decode()


def remote(path):
    request = Request(f"{REGISTRY}/{path}")
    request.add_unredirected_header("Authorization", f"Basic {AUTH}")
    for attempt in range(4):
        try:
            with urlopen(request, timeout=60) as response:
                return response.read()
        except HTTPError as error:
            if error.code == 404:
                return None
            if error.code not in {429, 500, 502, 503, 504} or attempt == 3:
                raise
        except (URLError, TimeoutError):
            if attempt == 3:
                raise
        time.sleep(2 ** (attempt + 1))


def payloads(pom):
    directory = pom.parent
    return sorted(p for p in directory.iterdir() if p.is_file() and
                  p.suffix not in {".md5", ".sha1", ".sha256", ".sha512"})


def local_file(path):
    # Los primeros Javadoc se generaron con el descriptor automático de módulo.
    if path.parent.parent.name in ORIGINAL and path.name.endswith("-javadoc.jar"):
        return TEMP / "original" / path.relative_to(STAGED)
    return path


def inspect(pom, *, just_deployed=False):
    artifact = pom.parent.parent.name
    records = {}
    missing = []
    for path in payloads(pom):
        key = path.relative_to(STAGED).as_posix()
        contents = remote(key)
        if contents is None:
            missing.append(key)
            continue
        digest = hashlib.sha256(contents).hexdigest()
        if not just_deployed and path.name.endswith(("-cyclonedx.json", "-cyclonedx.xml")):
            # El SBOM incluye datos de la ejecución. Conservar sus bytes y verificar
            # el checksum original de Maven, también al reanudar una recuperación.
            checksum = remote(key + ".sha1")
            if not checksum or checksum.decode().strip() != hashlib.sha1(contents, usedforsecurity=False).hexdigest():
                raise ValueError(f"Checksum del SBOM no válido: {key}")
        elif hashlib.sha256(local_file(path).read_bytes()).hexdigest() != digest:
            raise ValueError(f"El archivo publicado difiere de la reconstrucción: {key}")
        records[key] = digest
    if missing and (records or artifact in ORIGINAL):
        raise ValueError(f"Coordenada incompleta en el registro: {artifact}: {missing}")
    return records


def deploy(pom):
    artifact = pom.parent.parent.name
    prefix = f"{artifact}-{VERSION}"
    main_jar = pom.with_suffix(".jar")
    primary = main_jar if main_jar.is_file() else pom
    command = [str(MW), "-N", "-B", "-ntp",
               "org.apache.maven.plugins:maven-deploy-plugin:3.1.4:deploy-file",
               "-DrepositoryId=github", f"-Durl={REGISTRY}", f"-Dfile={primary}",
               f"-DpomFile={pom}", f"-Dpackaging={primary.suffix[1:]}"]
    attachments = [p for p in payloads(pom) if p not in {pom, primary}]
    classifiers = []
    for file in attachments:
        match = re.fullmatch(re.escape(prefix) + r"-([\w-]+)\.(jar|xml|json)", file.name)
        if not match:
            raise ValueError(f"Adjunto no reconocido: {file.name}")
        classifiers.append(match[1])
    if attachments:
        command.extend(["-Dfiles=" + ",".join(str(p) for p in attachments),
                        "-Dtypes=" + ",".join(p.suffix[1:] for p in attachments),
                        "-Dclassifiers=" + ",".join(classifiers)])
    subprocess.run(command, check=True)


def main():
    poms = sorted((STAGED / "pe/axiz").glob(f"*/{VERSION}/*.pom"))
    names = {p.parent.parent.name for p in poms}
    if VERSION == "2.0.0" and len(ORIGINAL) != 41:
        raise ValueError("El inventario original de 2.0.0 está incompleto")
    if len(names) != 265 or not (ORIGINAL | {"axiz-codegen", "axiz-parent-service", "axiz-test-spring-boot-starter"}) <= names:
        raise ValueError("El reactor local no contiene las coordenadas esperadas")
    # Verificar el inventario completo antes de la primera escritura.
    with ThreadPoolExecutor(max_workers=6) as pool:
        inventory = dict(zip(poms, pool.map(inspect, poms)))
    missing = [p for p in poms if not inventory[p]]
    print(f"{len(poms)} coordenadas, {len(missing)} pendientes", flush=True)
    publish = os.environ["PUBLISH"] == "true"
    if publish:
        for pom in missing:
            existing = inspect(pom)
            if existing:
                inventory[pom] = existing
            else:
                deploy(pom)
                inventory[pom] = inspect(pom, just_deployed=True)
            if not inventory[pom]:
                raise ValueError(f"No se pudo verificar {pom.name} tras la publicación")
    files = {name: digest for records in inventory.values() for name, digest in records.items()}
    (TEMP / "inventory.json").write_text(json.dumps({
        "source": os.environ["SOURCE_SHA"], "original_run": int(os.environ["ORIGINAL_RUN"]),
        "coordinates": len(poms), "planned_uploads": [p.parent.parent.name for p in missing],
        "published_files": files,
    }, indent=2) + "\n")
    if publish:
        inventory_digest = hashlib.sha256((TEMP / "inventory.json").read_bytes()).hexdigest()
        (TEMP / "verified.sha256").write_text(f"{inventory_digest}  inventory.json\n" + "".join(
            f"{digest}  {name}\n" for name, digest in sorted(files.items()) if name.endswith(".jar")
        ))


if __name__ == "__main__":
    main()
