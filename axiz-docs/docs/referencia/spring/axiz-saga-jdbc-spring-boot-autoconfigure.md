<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-saga-jdbc-spring-boot-autoconfigure

Persistencia JDBC opcional de sagas. Se instala `axiz-saga-jdbc-spring-boot-starter` para obtener las
políticas neutrales de saga más esta integración. Requiere un `DataSource`;
`axiz.saga.store=jdbc` selecciona JDBC. El starter base no instala ningún proveedor.

`axiz.saga.table` vale `axiz_saga` por defecto; `initialize-schema=EMBEDDED` crea
solo esquemas embebidos. En producción las migraciones aprovisionan el esquema explícitamente.
`axiz.saga.context-protection=envelope` requiere el `EnvelopeEncryptor` de la aplicación.

Las pruebas se ejecutan con `mvn -pl spring/axiz-saga-jdbc-spring-boot-autoconfigure -am test`.

El store confirma sus cambios independientemente del rollback de negocio. Una fuente Hikari genera
una reserva propia; `axizSagaDataSource` permite aportar una fuente dedicada cuyo cierre pertenece
al consumidor. Un store `SagaStateStore` propio desactiva la creación del pool y esquema automáticos.

`axiz.saga.pool.max-size=2` (1..32), `axiz.saga.pool.acquire-timeout=5s` (mínimo 250 ms) y
`axiz.saga.statement-timeout=5s` (positivo, máximo 1 minuto) acotan capacidad y espera.
El timeout JDBC se redondea hacia arriba al segundo. Las filas siguen sujetas a locks de base de
datos; las transacciones de negocio no deben modificar directamente las tablas internas de sagas.
Incluir esta reserva en el presupuesto total de conexiones por réplica y alertar por
`hikaricp.connections.pending` del pool terminado en `-saga`.

Sin Hikari se requiere `axizSagaDataSource` explícito. Las fuentes reconocidas sin pool se
envuelven en una reserva Hikari acotada; las fuentes dedicadas conservan los límites, las métricas
y el ciclo de vida configurados por su propietario.
