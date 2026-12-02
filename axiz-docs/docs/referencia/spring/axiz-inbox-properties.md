<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-inbox-properties

Contrato único de `axiz.inbox`. Este artefacto conserva defaults, validación e inmutabilidad de la capacidad; no contiene autoconfiguraciones, clientes ni acceso a infraestructura. Permite consumir su configuración sin activar la capacidad ni incorporar proveedores opcionales.

Los consumidores registran el mismo record `pe.axiz.spring.inbox.properties.AxizInboxProperties` con `@EnableConfigurationProperties`. El resto de la implementación permanece en su módulo de autoconfiguración.

`AxizInboxStoreProperties` es el único propietario de `axiz.inbox.table`, compartido por JDBC, R2DBC y DynamoDB. Cada proveedor registra este record y conserva únicamente sus opciones específicas.
