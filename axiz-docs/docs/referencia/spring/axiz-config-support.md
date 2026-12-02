<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-config-support

Política compartida que evita incluir valores rechazados de `axiz.*` en errores de conversión. No declara propiedades, beans, proveedores, post-processors ni importaciones automáticas. No realiza I/O.

`ConfigurationBindingPrivacy.binder(environment)` aplica la política en los lectores tempranos autorizados. Foundation registra el mismo `advisor()` para los contratos enlazados como beans. Los conversores no conservan su causa sensible; la excepción identifica la propiedad. La validación de constructores conserva sus mensajes y debe nombrar la propiedad sin incluir su valor.

Este soporte está separado de `axiz-config-properties` (contratos de datos) y de `axiz-config-spring-boot-autoconfigure` (composición e importaciones). Permite usar la privacidad desde logging, secretos y observabilidad sin activar foundation ni capacidades adicionales. Las lecturas siguen limitadas por la guardia de arquitectura; disponer de este helper no autoriza lecturas durante la creación de beans.

Pruebas: `./mvnw -pl spring/axiz-config-support -am verify -Pquality` desde `axiz-framework`.

`DeploymentEnvironmentPolicy` compara valores ya resueltos: impide que otra fuente reemplace el
selector declarado por un despliegue. No lee variables ni propiedades del proceso. Los lectores
autorizados aportan el valor declarado y el efectivo, sin publicarlos en errores.
