# Contribuciones

Estas reglas aplican a todos los componentes del repositorio: framework, herramientas, documentación,
demo y workflows compartidos. Mantienen el repositorio seguro para servicios bancarios de producción.

## Antes de empezar

- Las capacidades nuevas, los cambios incompatibles y las dependencias de terceros nuevas se discuten
  primero en un issue. Los cambios de API pública y las dependencias nuevas requieren revisión de un
  code owner, documentación de uso actualizada y las comprobaciones de compatibilidad e integración
  correspondientes.
- Nunca se hace commit de secretos, datos reales de clientes ni endpoints de producción. Los ejemplos
  locales usan solo los marcadores del ambiente local. El secret scanning de GitHub con push
  protection bloquea un secreto antes de que llegue al repositorio, y el hook de gitleaks de
  `.pre-commit-config.yaml` lo detecta antes del commit.
- No se agregan librerías deprecadas ni APIs o versiones que aún no se han publicado.

## Ramas y commits

- `main` contiene el código publicado. El trabajo ocurre en ramas de vida corta que llegan a `main` por
  pull request; no hay ramas `develop`, `release/*` ni `hotfix/*`. El CI corre en cada pull request, en
  cada push a `main` y en los tags de publicación.
- Los mensajes de commit y los títulos de los pull requests siguen Conventional Commits (`feat:`, `fix:`,
  `refactor:`, `docs:`, etc.). release-please deriva de ellos las versiones y los changelogs; un cambio
  incompatible se marca con `!` y un pie `BREAKING CHANGE:`. Ver [RELEASING.md](../RELEASING.md).
- `main` está protegida por los rulesets `axiz-main-bootstrap` y `axiz-revision-code-owner`: no admite
  push directo, force push ni borrado, y todo cambio entra por pull request con los hilos de revisión
  resueltos y las seis comprobaciones obligatorias en verde (`axiz-framework-pr`, `axiz-demo-pr`,
  `axiz-tools-pr`, `axiz-docs-site-pr`, `axiz-security-pr` y `axiz-workflows-policy`). Nadie puede
  omitir esas comprobaciones. Se permiten merge, squash y rebase. La firma de commits no es obligatoria.
- En WSL con `core.filemode=false`, los wrappers y los puntos de entrada de shell nuevos o renombrados
  se agregan con `git -c core.filemode=true add --all` para que su bit de ejecución llegue al commit. La
  comprobación de entradas del build verifica el índice.

## Pull requests

- Cada cambio llega con pruebas que habrían fallado sin él. Los controles de calidad exigen cobertura
  (líneas y ramas), pruebas de mutación en el núcleo, reglas de arquitectura y análisis estático.
- Las advertencias se corrigen, no se suprimen. Una supresión necesita un comentario que explique por
  qué el código es correcto (por ejemplo `@SuppressWarnings("EqualsGetClass")` con su motivo).
- Los tipos sin ambigüedad se importan en lugar de calificarlos en línea. La comprobación
  `UnnecessarilyFullyQualified` de Error Prone usa `WARN` por defecto; los módulos depurados fijan
  `axiz.errorprone.fqn.severity` en `ERROR`. La calificación se mantiene cuando los nombres colisionan y
  las fuentes generadas quedan a cargo de su generador.
- El `README.md` del módulo y el sitio de documentación se actualizan cuando cambia el comportamiento o
  el uso. Las APIs públicas llevan Javadoc.
- Revisiones: una aprobación de un code owner (`.github/CODEOWNERS`), que se descarta si llegan
  commits nuevos. El mantenedor puede fusionar sus propios pull requests sin esa aprobación, pero no
  sin las comprobaciones obligatorias.

## Comprobaciones locales

| Componente | Comando |
|---|---|
| Todo | `scripts/build.sh` desde la raíz del repositorio |
| `axiz-framework` | `./mvnw --bootstrap -B -ntp clean verify -Pquality` |
| `axiz-tools` | `./mvnw -B -ntp clean verify -Pquality` |
| `axiz-demo` | `./mvnw -B -ntp clean verify` y `scripts/test-all.sh` con la demo levantada |
| `axiz-docs` | `mkdocs build --strict` |
| `.github` | `actionlint` y `zizmor .github/workflows` |

`axiz-framework/.github/scripts/samples.sh` genera los proyectos de ejemplo por defecto del
catálogo; `MODE=all` genera la matriz completa de estructuras, extensiones, stacks y persistencia.
`reactive-native-sample.sh` requiere GraalVM JDK 25 y Docker: genera un servicio reactivo, ejecuta
sus pruebas en la JVM, compila el ejecutable nativo y lo arranca con sus dependencias locales hasta
que todas las sondas de salud responden UP.

Las pruebas no se ejecutan dentro de una imagen nativa (`native:test`): ArchUnit lee archivos de
clase, Mockito genera clases en ejecución y BlockHound se instala como agente, y nada de eso existe
en un ejecutable nativo. Las comprobaciones de bytecode e instrumentación corren en la JVM; el
ejecutable nativo se verifica de extremo a extremo con sus dependencias reales.

## Compatibilidad

Las APIs y SPIs públicas siguen versionado semántico. japicmp compara cada módulo con la última
versión publicada; ver la [política de API](../axiz-framework/docs/api/README.md). Los cambios se documentan en
el README del módulo y se aporta una receta de OpenRewrite cuando la transformación puede automatizarse.


## Configuración de capacidades

Una clave usada al crear beans se declara una sola vez en el record `@ConfigurationProperties`
de su dueño. Los consumidores inyectan ese contrato; para una capacidad opcional, usar un módulo
de contratos sin autoactivación o aislar las referencias con `@ConditionalOnClass`. Un
`ObjectProvider` resuelve ausencia de bean, no ausencia de clase. Las lecturas tempranas solo se
permiten en la lista cerrada y justificada de `ConfigurationAccessTest`; los helpers reciben la
selección ya resuelta. No agregar una interfaz `Condition` a un helper para eludir la regla.

Documentar cada componente en español y conservar default, ausencia, vacío y conversión. Las
pruebas deben comprobar binding, overrides parciales, valores inválidos, classpath sin proveedores
opcionales y ausencia de valores sensibles en `toString`, excepciones e informes de arranque.
La metadata manual solo corresponde a lecturas tempranas o hints; `ConfigurationMetadataTest`
comprueba las descripciones y los defaults generados. Para la política externa de pools, tres
módulos copian únicamente su fuente a `target/metadata-source`: Javac puede leer su Javadoc y
`-implicit:none` impide emitir otra copia del tipo de foundation.

Los servicios declaran paquete base y clase de arranque exacta y mantienen el umbral PIT mínimo de
81. Reservar `generated` para fuentes producidas bajo `target/generated-sources`: nunca ubicar
lógica manual allí ni excluir sus paquetes para elevar artificialmente la cobertura.
