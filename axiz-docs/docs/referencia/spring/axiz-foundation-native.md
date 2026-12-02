<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-foundation-native

Feature de construcción de GraalVM. El perfil `native` de `axiz-parent-service` añade este módulo para fijar la variante de endurecimiento dentro del binario compilado. No contiene beans, no elige proveedores por classpath y no lee propiedades para omitir controles.

Durante `spring-boot:process-aot` se ejecuta el verificador JVM de foundation, con los flags seguros del parent. Solo `native-image` procesa `native-image.properties` y transforma el marcador a `true`. El SDK hosted es una dependencia de compilación `provided`, confinada a este módulo; no alcanza el core ni la distribución JVM. API comprobada con GraalVM 25.0.3.

La inicialización en build se limita a `HardeningVariant`: no inicializar todos los paquetes de foundation ni secretos durante el build.
