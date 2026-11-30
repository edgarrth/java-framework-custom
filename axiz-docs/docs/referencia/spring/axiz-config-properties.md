<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-config-properties

Contrato tipado de `axiz.config.environment` y `axiz.config.required`. La capacidad config conserva la propiedad del contrato; este artefacto no activa lectores de Config Data, clientes remotos ni validadores. Las capacidades consumidoras registran el mismo tipo con `@EnableConfigurationProperties`. No contiene aliases ni otras capacidades.

La ausencia del entorno no habilita desarrollo. Solo los valores explícitos `local`, `test` y `ci` lo permiten conforme a `Environments`.

`ApplicationIdentityProperties` conserva el nombre externo `spring.application.name` sin default
común. El consumidor elige `requiredName()` o `nameOrApplication()` según su contrato. No activa
foundation, observabilidad, importaciones ni proveedores. `AxizConfigProperties` también documenta
`axiz.config.enabled`; las condiciones conservan su propia decisión de composición.
