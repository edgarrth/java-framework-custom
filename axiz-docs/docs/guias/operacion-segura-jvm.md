# Operación segura de JVM y diagnóstico

Los servicios que incluyen foundation verifican los flags efectivos antes de importar Config Data
y secretos. En entornos desplegados se exige `DisableAttachMechanism=true`,
`HeapDumpOnOutOfMemoryError=false`, `CreateCoredumpOnCrash=false`,
`HeapDumpBeforeFullGC=false`, `HeapDumpAfterFullGC=false` y `ManagementServer=false`. El parent de servicios incorpora
esos flags a Jib y a la JVM que prepara AOT. La verificación ocurre después de
SPRING_APPLICATION_JSON y antes de Config Data. No poder consultar un flag o el MXBean impide arrancar.

Solo `axiz.config.environment=local`, `test` o `ci`, definido en las fuentes de arranque, permite
la excepción de desarrollo. El chart define `AXIZ_CONFIG_ENVIRONMENT`. Si declara un entorno desplegado, el proceso
rechaza cualquier fuente que resuelva un selector diferente, incluidas las variantes de nombres
aceptadas por el binding de Spring. Un selector ausente o
desconocido se considera desplegado; activar un perfil Spring `local` no concede una excepción.

## Verificar un despliegue

Inspeccionar el entrypoint de la imagen aprobada, el manifiesto renderizado y los logs de arranque.
En un entorno de prueba, añadir `-XX:+PrintFlagsFinal` a `JAVA_TOOL_OPTIONS`, conservando el
entrypoint, y comprobar los seis valores efectivos. Repetir con opciones contrarias en
`JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS` y `_JAVA_OPTIONS`: prevalecer los flags seguros permite
arrancar; quedar un flag inseguro debe abortar antes de estar listo. El chart rechaza
variables JVM reservadas, redefiniciones del selector y opciones contrarias en `javaOpts`; no
sustituye las políticas de admisión. Las propiedades `com.sun.management.jmxremote*` y
`com.sun.management.config.file` también se rechazan: el agente activado por propiedades no
necesariamente cambia `ManagementServer`.

El selector de desarrollo es una entrada de confianza del despliegue. Ambos verificadores registran
un WARN cuando lo usan para omitir el control. El chart reserva `AXIZ_CONFIG_ENVIRONMENT`,
`JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS`, `_JAVA_OPTIONS` y `SPRING_APPLICATION_JSON`: deben
configurarse por las entradas controladas, sin duplicarlas en `env`. Fuera del chart, quien pueda
modificar argumentos o propiedades del proceso puede seleccionar desarrollo; la admisión y los
permisos operativos deben impedirlo en producción.

Observabilidad bloquea la reapertura de `heapdump` fuera de desarrollo. Evalúa el acceso específico,
el default general y el máximo permitido después de Config Data, y lo vuelve a comprobar después
de registrar las definiciones de beans (incluyendo `@PropertySource`). En despliegues rechaza
además cualquier definición de `HeapDumpWebEndpoint` antes de crear beans. La garantía requiere el módulo de
observabilidad. Probar que el endpoint no está registrado y que una petición autenticada con
permisos de Actuator recibe 404; un 401/403 genérico no acredita su ausencia. La exposición web por
sí sola no concede acceso al endpoint.

## Controles de plataforma

El chart usa usuario sin privilegios, raíz de solo lectura y capacidades eliminadas. La plataforma
debe mantener esas restricciones y limitar las identidades que pueden modificar imágenes,
entrypoints, argumentos y agentes estáticos. Los agentes autorizados forman parte del código de
confianza; los flags no protegen frente a código arbitrario dentro de la JVM.

Las identidades ordinarias de producción no deben disponer de `pods/exec`, `pods/attach`,
`pods/portforward` ni `pods/ephemeralcontainers`. Aplicar admisión para rechazar depuración
privilegiada, `_JAVA_OPTIONS` y cambios no autorizados de `command`/`args`. Revisar la configuración
de core dumps del nodo, incluido `kernel.core_pattern` y `systemd-coredump`, con el equipo de
plataforma. Estas restricciones deben verificarse en el clúster; una plantilla no demuestra que
estén aplicadas.

## Diagnóstico excepcional

Utilizar un rol temporal con aprobación, caducidad y registro de acceso. La auditoría Kubernetes
registra quién abre `exec`/`attach` y cuándo; no graba lo sucedido dentro de una sesión interactiva.
Si la política exige grabación, proporcionar un mecanismo específico con tratamiento de secretos.

El diagnóstico de memoria se realiza en un entorno segregado y con una imagen preparada para ese
fin, sin reactivar flags en producción. Guardar los artefactos en volumen cifrado y restringido,
registrar creación y accesos, aplicar la retención del consumidor y verificar su eliminación al
cerrar el incidente cuando esa política lo permita.

El chart rechaza `StartFlightRecording`, `FlightRecorderOptions`, `OnError` y
`OnOutOfMemoryError`. Fuera del chart, los argumentos de diagnóstico y los agentes siguen siendo
entradas privilegiadas: la comprobación de seis flags no bloquea todo comando arbitrario ni
todo uso programático de JFR.

Los heap dumps y grabaciones JFR son potencialmente sensibles. Un servicio que procesa PAN puede
dejar datos de titular en memoria y en el volcado; no asumir que cualquier grabación JFR contiene
esos datos ni que el conjunto de controles certifica cumplimiento PCI. La limpieza de `char[]` es
de mejor esfuerzo y no garantiza la ausencia de otras copias en memoria.

## Variante nativa y preparación AOT

`spring-boot:process-aot` sigue siendo ejecución JVM y aplica sus controles. La Feature de
`axiz-foundation-native` transforma el marcador únicamente durante `native-image`; propiedades
como `org.graalvm.nativeimage.imagecode=runtime` no permiten omitir verificaciones en HotSpot.
La inicialización durante el build se limita al marcador, no a clases que carguen secretos.

Revisar el POM efectivo, argumentos y archivos `native-image.properties`. No habilitar
monitorización `heapdump`, `jmxserver`, `jmxclient`, `all` ni una opción general que los incluya.
Una revisión de configuración y una prueba AOT no acreditan el funcionamiento del binario nativo:
debe compilarse y ejecutarse para publicar esa garantía. Conservar versión del builder, hashes,
comandos, resultados y el alcance concreto de cada prueba.

Los mismos seis flags se aplican a `spring-boot:run` mediante el parent de servicios y a los
lanzadores de JAR de la demo. Un `java -jar` manual necesita esos flags o un selector explícito
`AXIZ_CONFIG_ENVIRONMENT=local` para desarrollo; el perfil Spring `local` se lee después de la
guardia temprana y por sí solo no la omite. La secuencia temprana es JSON (+5), guardia JVM (+6),
registro de imports Axiz (+7) y Config Data (+10).

Los charts normalizan comillas antes de validar y rechazan las formas `=` y `:` de JFR, además
de JDWP, `-Xdebug`, `-javaagent` y `-agentpath`. Estos filtros cubren esas entradas conocidas;
no sustituyen el control de quién puede modificar el despliegue o ejecutar código privilegiado.
