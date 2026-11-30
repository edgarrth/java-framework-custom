<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-messaging-properties

Contrato único de `axiz.messaging`. Este artefacto conserva defaults, validación e inmutabilidad de la capacidad; no contiene autoconfiguraciones, clientes ni acceso a infraestructura. Permite consumir su configuración sin activar la capacidad ni incorporar proveedores opcionales.

Los consumidores registran el mismo record `pe.axiz.spring.messaging.properties.AxizMessagingProperties` con `@EnableConfigurationProperties`. El resto de la implementación permanece en su módulo de autoconfiguración.

`AxizMessagingAwsClientProperties` es el único propietario de `axiz.messaging.aws.api-call-timeout`. SNS y SQS comparten el presupuesto y su validación sin que este módulo dependa de ninguno de sus SDK.
