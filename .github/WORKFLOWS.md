# Workflows

Los pipelines usan funciones nativas de GitHub y herramientas estándar: atestaciones de
artefactos para procedencia y SBOM, CodeQL, Dependabot, secret scanning con push
protection, ambientes con reglas de protección y release-please. No hay acciones propias; los
pocos scripts que quedan son pruebas de producto del framework.

## Workflows reutilizables

Los consumen los servicios y librerías generados, fijados al tag inmutable de la release de
workflows (`axiz-workflows-vX.Y.Z`). El contrato completo está en [pipelines](docs/pipelines.md).

| Workflow | Uso |
|---|---|
| `lib-build.yaml` | Verifica un proyecto Maven y, si se pide, lo publica en GitHub Packages con procedencia atestiguada |
| `service-build.yaml` | Verifica un servicio, publica imagen y chart en GHCR y atestigua procedencia y SBOM |
| `service-deploy.yaml` | Verifica la atestación de un digest y lo despliega en un ambiente por GitOps |
| `release.yaml` | Pull request de release y tags con release-please |
| `framework-snapshot.yaml` | Uso interno del monorepo: compila el framework una vez por run y lo comparte como artefacto |
| `framework-samples.yaml` | Uso interno del monorepo: genera los proyectos de ejemplo y los construye con el perfil quality en shards paralelos |
| `product-scope.yaml` | Uso interno del monorepo: decide si un pull request afecta a un producto comparando el cambio con las rutas de su filtro de push |

## Workflows del monorepo

| Workflow | Cuándo corre | Qué hace |
|---|---|---|
| `framework.yaml` | Cambios en `axiz-framework`; tag `axiz-framework-v*` | Build con calidad repartido por capas en jobs paralelos, compatibilidad de API con japicmp, ejemplos generados; publica con el tag |
| `framework-nightly.yaml` | Cada noche | Todas las combinaciones generadas, ejemplos nativos y aceptación reactiva nativa |
| `tools.yaml` | Cambios en `axiz-tools` o el framework; tag `axiz-tools-v*` | CLI, Initializr y recetas; con el tag publica artefactos, imagen y binarios nativos |
| `demo.yaml` | Cambios en `axiz-demo` o el framework | Cada servicio con `service-build`; cobertura de capacidades |
| `demo-deploy.yaml` | Manual | Promueve un digest atestiguado de un servicio a dev, qa o prod |
| `java-bases.yaml` | Manual | Construye, escanea con Trivy y publica en GHCR las bases Java 25 (`java-jre` y `java-jdk`, amd64 y arm64) con su manifiesto multiplataforma atestiguado |
| `demo-nightly.yaml` | Días hábiles | Demo completa en kind con prueba de humo y DAST, e imágenes nativas |
| `docs.yaml` | Cada pull request; tag `axiz-docs-v*` | Referencia al día, lint y build estricto; publica en Pages con el tag |
| `security.yaml` | Cada pull request, main y semanal | CodeQL, reglas Semgrep de Axiz, configuración insegura y secretos en las fuentes |
| `maven-dependency-graph.yaml` | Cambios de Maven en PR y main, o manual en main | Resuelve los tres reactores Maven y publica sus dependencias directas y transitivas en el grafo de GitHub desde main |
| `images.yaml` | Cambios en las recetas de imágenes, main y semanal | Construye y escanea con Trivy las imágenes de infraestructura local y las bases de ejecución; mantiene el caché de capas en GHCR |
| `workflows.yaml` | Cada pull request | actionlint y zizmor sobre los workflows |
| `release-self.yaml` | Cada push a main | release-please del monorepo |

## Checks requeridos

Cada PR debe pasar seis checks de GitHub Actions antes de fusionarse en `main`.
Son `axiz-workflows-policy`, `axiz-security-pr`, `axiz-docs-site-pr`,
`axiz-framework-pr`, `axiz-demo-pr` y `axiz-tools-pr`.

Los tres workflows de producto se inician en cada PR. Cada uno compara el cambio completo
con las rutas declaradas en su filtro de push. Un cambio en `axiz-framework/` exige las tres
suites. Para un producto afectado, el check de cierre exige éxito en todos sus jobs de
verificación. Para un producto ajeno al cambio, comprueba que esos jobs se omitieron.
Un error al determinar el alcance bloquea el check. La verificación Maven de tools exige
Docker para la prueba de integración de la CLI con PostgreSQL.

Un PR solo se bloquea por lo que su cambio puede romper. Las verificaciones lentas o que
dependen de terceros corren igual, pero no lo bloquean:

| Verificación | En un PR | Dónde bloquea |
|---|---|---|
| Compilación, pruebas, formato, Checkstyle, Error Prone, SpotBugs, JaCoCo | Bloquea | Siempre |
| Compatibilidad de API (japicmp), con la versión base compilada desde su tag | Bloquea | Siempre |
| CodeQL, Semgrep, configuración insegura y secretos en las fuentes | Bloquea | Siempre |
| Vulnerabilidades de librerías en Dependabot | Dependabot abre un PR si encuentra una corrección | Revisión de alertas según la [política de seguridad](SECURITY.md) |
| PIT (mutation testing) | No se ejecuta | main, tags y verificaciones nocturnas |
| Ejemplos generados (`samples`, `samples-quality`) | Informa | Publicación con el tag y cada noche |
| Imágenes de infraestructura (`images.yaml`) | Solo si el PR cambia una receta | main y la ejecución semanal |

La rama del PR no necesita estar al día con `main` para fusionarse: los checks de `main` y las
verificaciones nocturnas detectan una integración rota. Un push nuevo cancela la verificación
anterior de la misma rama o PR; los tags, que publican, nunca se cancelan.

## Actualizaciones de seguridad de dependencias

En **Settings → Advanced Security**, el repositorio usa **Dependabot alerts** y **Dependabot
security updates**. Dependabot intenta abrir el PR contra `main` al detectar una alerta con
corrección disponible. Los PR pasan por los checks y la aprobación habituales.

El workflow de Maven publica en el grafo el árbol resuelto de `axiz-framework`, `axiz-demo` y
`axiz-tools`. En un PR el workflow valida la resolución. GitHub recibe los snapshots en `main` y
Dependabot los usa para evaluar las dependencias transitivas. El intervalo de `dependabot.yml`
pertenece a las actualizaciones rutinarias de versión, deshabilitadas en la entrada de Maven.
Las plantillas de servicios, librerías y starters incluyen `.github/dependabot.yml`. Cada repositorio
generado activa las dos opciones de Dependabot en su propia configuración de GitHub.

### Resolución y publicación del grafo Maven

1. `framework / install` instala el framework del mismo commit y guarda el repositorio Maven local
   de Axiz como artefacto de la ejecución.
2. `resolve` ejecuta `dependency:tree` con el perfil `quality` para cada reactor. Maven guarda
   `target/dependency-tree.json` por módulo y `maven-dependency-snapshot.py` genera un JSON por
   reactor. El JSON registra el POM de origen, las versiones resueltas y las relaciones directas y
   transitivas.
3. `submit` envía los tres JSON a la API de Dependency Submission con el `GITHUB_TOKEN` del job
   y el permiso `contents: write`. Este job se ejecuta desde `main`.

### Verificación del flujo

1. En **Settings → Advanced Security**, confirma que **Dependabot alerts** y **Dependabot security
   updates** estén habilitados.
2. En **Actions → maven-dependency-graph**, ejecuta **Run workflow** y selecciona `main`. Comprueba
   que la instalación del framework y los tres jobs `resolve` terminen correctamente.
3. Abre el log de `submit` y comprueba que la API devuelva `SUCCESS` para cada reactor. Consulta el
   inventario en **Insights → Dependency graph** y las alertas en **Security → Dependabot**.
4. Si hay un PR de seguridad abierto, comprueba que apunte a `main`, esté vinculado a su alerta y
   ejecute los checks requeridos del repositorio.

## Otros archivos

- `dependabot.yml`: configuración de los PR de seguridad Maven del monorepo.
- `gitops/`: plantillas de Argo CD y la política de admisión de Kyverno.
- `security/`: datos de Trivy y declaraciones VEX revisadas.
- `scripts/`: sincronización de las recetas de contenedores locales y generación de la receta de
  WireMock desde su lock; `requirements.txt` fija por hash sus dependencias.
- `zizmor.yml`: configuración del auditor de workflows.
