# CI/CD

Los pipelines son **workflows reutilizables** del monorepo `edgarrth/java-framework-custom` que
cada servicio o librería invoca fijados por el tag inmutable de su release
(`axiz-workflows-vX.Y.Z`). Se apoyan en funciones nativas de GitHub (atestaciones de artefactos,
ambientes con reglas de protección, CodeQL, Dependabot, secret scanning) y en
herramientas estándar (Maven, Jib, Helm, Trivy, oasdiff); no hay acciones propias.

| Workflow | Disparador | Qué hace |
|---|---|---|
| `service-build.yaml` | pull request y push del servicio | `verify -Pquality` (Spotless, Checkstyle, Error Prone con NullAway, SpotBugs con FindSecBugs, ArchUnit, JaCoCo, PIT), compatibilidad del contrato OpenAPI (oasdiff) y chart (helm lint y kubeconform por ambiente). En `main` y en los tags publica la imagen con Jib en GHCR, analiza los paquetes del sistema operativo por digest y atestigua la procedencia y el SBOM |
| `service-deploy.yaml` | después del build en `main` (dev) o manual | verifica la atestación del digest con `gh attestation verify` y escribe el estado deseado en el repositorio GitOps (ver [Despliegue](despliegue.md)) |
| `lib-build.yaml` | pull request y push de una librería | `verify -Pquality`. Con un tag ejecuta `deploy` a GitHub Packages con procedencia atestiguada de cada jar |
| `release.yaml` | push a `main` | release-please: pull request de release con versión y changelog; al fusionarlo, tag y release |
| Dependabot | cambios de manifiestos en la rama por defecto o avisos nuevos de GitHub | evalúa el grafo y abre PR de seguridad si encuentra una corrección aplicable |
| `maven-dependency-graph.yaml` | cambios de Maven en el monorepo | valida la resolución en los PR y publica en GitHub las dependencias directas y transitivas de `main` |

El contrato completo de entradas, salidas y permisos está en `.github/docs/pipelines.md`.

## El pipeline de un servicio

```mermaid
flowchart LR
  C[Commit] --> B[service-build]
  B --> A[Imagen y chart en GHCR con procedencia y SBOM atestiguados]
  A --> V[dev automático]
  A --> Q[qa manual]
  A --> P[prod con aprobación del ambiente]
```

`ci.yaml` construye, valida y publica; en `main` despliega en dev cuando el repositorio define
`AXIZ_GITOPS_REPOSITORY`. `deploy.yaml` promueve un digest ya construido a otro ambiente. Promover
y volver atrás reutilizan la misma imagen, sin ejecutar Maven ni Jib.

## Reglas de seguridad

- Acciones de terceros **fijadas por SHA** con el comentario de su versión. Dependabot puede
  proponer actualizaciones de seguridad para las acciones que GitHub identifica en el grafo.
  Los workflows de Axiz se fijan por el tag de una release inmutable.
- Permisos mínimos por job: `packages: write`, `id-token: write` y `attestations: write` solo en
  los jobs que publican.
- Sin caché de dependencias en los jobs que publican, para evitar el envenenamiento de caché.
- `actionlint` y `zizmor` revisan los workflows en cada pull request.
- Ambientes `dev`, `qa` y `prod` con revisores requeridos en `prod` y ramas permitidas; el job de
  despliegue no empieza hasta cumplirlas.
- Toda imagen se publica con su procedencia SLSA y su SBOM como atestaciones de GitHub;
  `service-deploy` y la política de admisión de Kyverno las verifican.
- Dependabot evalúa las vulnerabilidades de librerías. Las alertas se revisan antes del merge y
  de publicar. El escaneo de imágenes bloquea vulnerabilidades MEDIUM, HIGH o CRITICAL en los
  paquetes que inspecciona. Las excepciones de Trivy se documentan con justificación y vigencia.
- El wrapper de Maven verifica la distribución contra el SHA-512 fijado en
  `maven-wrapper.properties` antes de ejecutarla.
- Un cambio incompatible en el contrato OpenAPI rompe el pull request, salvo que se acepte de forma
  explícita en `src/main/openapi/breaking-changes.txt`, que revisa el code owner.
- `security.yaml` ejecuta CodeQL, Semgrep y los controles de configuración y secretos de Trivy
  en cada pull request, en `main` y semanalmente. Los resultados quedan en code scanning.

## Ramas y versiones

`main` es la referencia estable. Los commits y títulos de pull request siguen Conventional
Commits; la versión de cada servicio evoluciona independientemente de Axiz.

Un proyecto nuevo nace con el pom en `0.1.0-SNAPSHOT` y el chart en `0.1.0`, que es la versión
hacia la que trabaja. `version.txt` y `.release-please-manifest.json` guardan la última versión
liberada y nacen en `0.0.0`, porque todavía no hay ninguna. Mientras no hay release,
release-please usa `initial-version`, que la plantilla fija en `0.1.0` (sin ese valor propondría
`1.0.0`). Desde ahí cada release sigue Conventional Commits: un `fix:` sube el parche, un `feat:`
la menor y un cambio incompatible (`feat!:` o `BREAKING CHANGE`) la mayor. La Initializr sube el
proyecto con el commit `feat: generate <nombre> with axiz initializr`, que abre el changelog.

Solo el tag de una release publica esa versión: la imagen recibe el tag `<versión>` y el chart se
publica con ella. `main` publica la imagen con el commit como tag y el chart como
`<versión del pom>-g<sha>`, así una versión liberada nunca se sobrescribe con código posterior.

## Configuración del repositorio

Los servicios, librerías y starters generados incluyen `.github/dependabot.yml`. Habilita
**Dependency graph**, **Dependabot alerts** y **Dependabot security updates** en
**Settings → Advanced Security** del repositorio. Dependabot abre los PR contra la rama por
defecto cuando hay una alerta y una corrección aplicable. El intervalo del YAML se reserva
para actualizaciones rutinarias de versión, desactivadas en la entrada Maven.

El monorepo publica el árbol resuelto de sus tres reactores mediante el workflow del grafo.
En repositorios generados con un POM en la raíz, la opción **Automatic dependency submission**
de GitHub permite incorporar las dependencias Maven transitivas que descubre durante el build.

| Tipo | Nombre | Para qué |
|---|---|---|
| Token automático | `GITHUB_TOKEN` | lectura de GitHub Packages; publicación de paquetes, imágenes, charts y atestaciones |
| Secretos | `RELEASE_APP_CLIENT_ID`, `RELEASE_APP_PRIVATE_KEY` | GitHub App de release-please (sus tags disparan la publicación) |
| Secretos | `GITOPS_APP_CLIENT_ID`, `GITOPS_APP_PRIVATE_KEY` | GitHub App que solo puede escribir en el repositorio GitOps |
| Variable | `AXIZ_GITOPS_REPOSITORY` | repositorio GitOps `owner/name`; sin ella no hay despliegue automático en dev |
| Variable opcional | `AXIZ_BASE_IMAGE` | imagen base fijada por digest; por defecto la del POM |
| Variable opcional | `AXIZ_NATIVE` | `true` para compilar y publicar la imagen nativa |

## Componentes del monorepo

`edgarrth/java-framework-custom` contiene framework, herramientas, documentación y workflows,
con versiones independientes y los tags `axiz-framework-vX.Y.Z`, `axiz-tools-vX.Y.Z`,
`axiz-docs-vX.Y.Z` y `axiz-workflows-vX.Y.Z`. Sus productos llaman a los workflows reutilizables
desde el mismo commit, así que sus checks funcionan antes de cualquier release. El procedimiento
de publicación está en `RELEASING.md`, en la raíz del repositorio.
