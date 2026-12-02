<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-extension-cqrs-spring-boot-starter

Starter de composición: conserva la dependencia pública y reúne las capacidades necesarias
para este estilo. No contiene clases, recursos de autoconfiguración ni pruebas propias.

La implementación, el registro de Spring, las propiedades y sus pruebas están en
[`axiz-extension-cqrs-spring-boot-autoconfigure`](axiz-extension-cqrs-spring-boot-autoconfigure.md). Sus paquetes Java se conservan;
el nombre JPMS del starter termina en `.starter` para evitar colisiones.

```xml
<dependency>
  <groupId>pe.axiz</groupId>
  <artifactId>axiz-extension-cqrs-spring-boot-starter</artifactId>
</dependency>
```

La versión la gestiona `axiz-bom`. Ejecuta las pruebas desde el framework con
`./mvnw -pl extensions/cqrs/axiz-extension-cqrs-spring-boot-autoconfigure -am verify`.
