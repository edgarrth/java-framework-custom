<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-scheduling-dynamodb-spring-boot-autoconfigure

Integración de scheduling con DynamoDB.

Este módulo es dueño de la API `pe.axiz.spring.scheduling.dynamodb`.

## Selección

Las versiones las gestiona `axiz-bom`; las aplicaciones heredan `axiz-parent-service`.

```xml
<dependency>
  <groupId>pe.axiz</groupId>
  <artifactId>axiz-scheduling-dynamodb-spring-boot-starter</artifactId>
</dependency>
```

El starter asociado selecciona este proveedor. El código de aplicación usa los puertos de la
capacidad; las clases de autoconfiguración no se importan en controladores, servicios de
aplicación ni modelos de dominio.

## Tipos

Tipos públicos que declara este módulo:

- `AxizSchedulingDynamoDbAutoConfiguration`

## Configuración

El nombre de la tabla se enlaza mediante `AxizSchedulingStoreProperties`, cuyo propietario es `axiz-scheduling-spring-boot-autoconfigure`.

Prefijos de propiedades consumidos: `axiz.scheduling.*`.

## Operación

Se proporcionan región, identidad de carga de trabajo, TLS y permisos mínimos para los recursos de
AWS seleccionados. Las tablas, colas, tópicos, claves y buckets de producción se aprovisionan con IaC
revisada. Las pruebas con LocalStack ejercitan el comportamiento, pero no certifican el IAM desplegado
ni la durabilidad del servicio. Nunca se colocan credenciales de larga duración en el YAML generado.

## Verificación

Desde `axiz-framework`:

```bash
./mvnw -pl spring/axiz-scheduling-dynamodb-spring-boot-autoconfigure -am test
```

La verificación completa es `./mvnw clean install -Pquality -Daxiz.it.requireDocker=true`.
Las pruebas de integración de proveedores están en `quality/axiz-store-integration-tests` y requieren Docker.
