# Publicación de Axiz

El repositorio `edgarrth/java-framework-custom` publica cuatro componentes con versiones
independientes. La demo es un consumidor del framework y no se publica como SDK.

| Directorio | Componente | Formato del tag | Qué publica el tag |
|---|---|---|---|
| `axiz-framework` | Framework y motor de generación | `axiz-framework-vX.Y.Z` | Artefactos Maven en GitHub Packages (`framework.yaml`) |
| `axiz-tools` | CLI, Initializr y recetas | `axiz-tools-vX.Y.Z` | Artefactos Maven, imagen del Initializr y binarios nativos de la CLI (`tools.yaml`) |
| `axiz-docs` | Sitio de documentación | `axiz-docs-vX.Y.Z` | Sitio en GitHub Pages (`docs.yaml`) |
| `.github` | Workflows reutilizables | `axiz-workflows-vX.Y.Z` | Release que fijan los servicios y librerías generados |

Todo artefacto publicado lleva su atestación de procedencia de GitHub y se verifica con
`gh attestation verify`.

## Configuración del repositorio

- **Rama de publicación.** Para integrar en `main` se exige un PR, resolver las conversaciones y
  pasar los seis checks obligatorios: `axiz-workflows-policy`, `axiz-security-pr`,
  `axiz-docs-site-pr`, `axiz-framework-pr`, `axiz-demo-pr` y `axiz-tools-pr`.
- **Aprobación.** `@edgarrth` es el único Code Owner. En los PR abiertos por la App de release puede
  aprobar desde **Files changed → Review changes**. En sus propios PR puede confirmar la fusión
  mediante la excepción de revisión de `axiz-revision-code-owner`. La excepción se asigna al ID
  de su cuenta y se aplica únicamente a través de un PR. Los checks técnicos siguen siendo obligatorios.
- **Releases inmutables:** activas en Settings > General > Releases, de modo que un tag publicado
  nunca cambia de contenido.
- GitHub protege los pushes con secret scanning. Dependabot evalúa las dependencias y
  `security.yaml` ejecuta CodeQL.
- **Ambientes:** `dev`, `qa` y `prod` con sus reglas de protección (revisores requeridos y ramas
  permitidas), y `github-pages` para el sitio.

## GitHub Apps

| Rol | Workflow | Permisos de repositorio | Configuración |
|---|---|---|---|
| Release del monorepo | `release-self.yaml` | Contents, Pull requests y Workflows: escritura | variable `RELEASE_APP_CLIENT_ID`, secreto `RELEASE_APP_PRIVATE_KEY` |
| Release de consumidores | `release.yaml` | Contents y Pull requests: escritura | secretos `RELEASE_APP_CLIENT_ID` y `RELEASE_APP_PRIVATE_KEY` |
| GitOps | `service-deploy.yaml` | Contents: escritura, solo en el repositorio GitOps | secretos `GITOPS_APP_CLIENT_ID` y `GITOPS_APP_PRIVATE_KEY`, variable `AXIZ_GITOPS_REPOSITORY` |

Los tags se crean con el token de la App y no con `GITHUB_TOKEN`, porque los eventos creados
con `GITHUB_TOKEN` no disparan otros workflows y el tag debe disparar la publicación.

## Flujo de una versión

1. Los commits siguen Conventional Commits; release-please mantiene un pull request de release
   por componente con la versión siguiente y el changelog.
2. Al fusionar ese pull request, release-please crea el tag y la release del componente.
3. El tag dispara el workflow del producto, que verifica y publica con atestaciones. Las
   releases del framework y de las herramientas se crean como borrador y se publican cuando sus
   artefactos ya están disponibles.
4. Con la release de workflows, release-please actualiza también el tag `axiz-workflows-v*`
   que usan las plantillas del generador y los servicios de la demo.

`release-please-config.json` y `.release-please-manifest.json` son el estado de publicación;
`bootstrap-sha` fija el inicio del historial de la primera versión. La compatibilidad de la API
pública se comprueba con japicmp contra la última versión publicada; ver la
[política de API](axiz-framework/docs/api/README.md).

## Primera publicación

Los productos del monorepo llaman a los workflows reutilizables desde el mismo commit
(`./.github/workflows/...`), así que todos los checks funcionan antes de que exista cualquier
release. El orden recomendado es publicar primero la release de workflows (para los consumidores
externos), luego el framework y después las herramientas y la documentación.

## Mantenimiento de versiones

Dependabot abre PR de seguridad a partir del grafo de GitHub, que el monorepo actualiza con los
tres reactores Maven. El cambio en el POM pasa por las pruebas y la revisión habitual. Los
repositorios generados llevan `.github/dependabot.yml` y habilitan las alertas y las correcciones
en su configuración de GitHub. Release-please mueve las referencias del monorepo a sus versiones
publicadas. Las acciones se fijan por SHA y las imágenes por tag y digest.

## Bases Java para Jib

Para actualizar los parches de Alpine o las bases de Azul, ejecuta el workflow
`java-bases` en `main`. Construye el JRE de los servicios y el JDK que usa el
Initializr, verifica Java 25 y escanea cada imagen en AMD64 y ARM64. Tras publicar
los índices con su atestación, usa los digests del resumen del workflow para actualizar
el POM de `axiz-parent-service`, el de `axiz-initializr` y la matriz de `images.yaml`
en la misma PR.
