<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-tenancy-properties

Contrato único de `axiz.tenancy`. Este artefacto conserva defaults, validación e inmutabilidad de la capacidad; no contiene autoconfiguraciones, clientes ni acceso a infraestructura. Permite consumir su configuración sin activar la capacidad ni incorporar proveedores opcionales.

Los consumidores registran el mismo record `pe.axiz.spring.tenancy.properties.AxizTenancyProperties` con `@EnableConfigurationProperties`. El resto de la implementación permanece en su módulo de autoconfiguración.
