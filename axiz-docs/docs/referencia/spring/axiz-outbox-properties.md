<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-outbox-properties

Contrato único de `axiz.outbox`. Este artefacto conserva defaults, validación e inmutabilidad de la capacidad; no contiene autoconfiguraciones, clientes ni acceso a infraestructura. Permite consumir su configuración sin activar la capacidad ni incorporar proveedores opcionales.

Los consumidores registran el mismo record `pe.axiz.spring.outbox.properties.AxizOutboxProperties` con `@EnableConfigurationProperties`. El resto de la implementación permanece en su módulo de autoconfiguración.

`AxizOutboxStoreProperties` concentra `table`, `audit-chain-table` y `audit-statement-timeout` bajo `axiz.outbox`. Los proveedores JDBC y R2DBC registran ese contrato común; la inicialización JDBC del esquema y el timeout operativo R2DBC permanecen en sus respectivos módulos.
