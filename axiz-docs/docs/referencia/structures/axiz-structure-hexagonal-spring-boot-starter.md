<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-structure-hexagonal-spring-boot-starter

Starter de composición: conserva la dependencia pública y reúne las capacidades necesarias
para este estilo. No contiene clases, recursos de autoconfiguración ni pruebas propias.

La implementación, el registro de Spring, las propiedades y sus pruebas están en
[`axiz-structure-hexagonal-spring-boot-autoconfigure`](axiz-structure-hexagonal-spring-boot-autoconfigure.md). Sus paquetes Java se conservan;
el nombre JPMS del starter termina en `.starter` para evitar colisiones.

```xml
<dependency>
  <groupId>pe.axiz</groupId>
  <artifactId>axiz-structure-hexagonal-spring-boot-starter</artifactId>
</dependency>
```

La versión la gestiona `axiz-bom`. Ejecuta las pruebas desde el framework con
`./mvnw -pl structures/hexagonal/axiz-structure-hexagonal-spring-boot-autoconfigure -am verify`.
