<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-parent-starter

Parent para starters Spring que solo componen dependencias. Hereda la configuración de
`axiz-parent-spring`, pero permite no tener pruebas propias porque no contiene lógica ejecutable.
Enforcer rechaza `src/main/java`, una ruta `sourceDirectory` personalizada y los directorios
convencionales de Kotlin/Groovy, incluso sin el perfil `quality`: el código y sus pruebas
pertenecen al módulo autoconfigure correspondiente.

Los starters con código, como `axiz-test-spring-boot-starter` y los de estructuras/extensiones,
conservan `axiz-parent-spring` y deben tener pruebas propias. No deben heredar este parent para
eludir la cobertura.

Desde `axiz-framework`, verificar un starter con:

```bash
./mvnw -pl spring/axiz-web-spring-boot-starter -am verify -Pquality
```

El perfil `quality` exige pruebas mediante Surefire en los módulos con lógica; JaCoCo mantiene
los umbrales por módulo. `-DskipTests` es una omisión explícita de pruebas, no una validación de
calidad completa.
