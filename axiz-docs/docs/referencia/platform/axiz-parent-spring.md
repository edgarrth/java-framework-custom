<!-- GENERADO por scripts/sync_reference.py desde axiz-framework: no editar -->
# axiz-parent-spring

Parent de autoconfiguraciones y bibliotecas Spring de la capa 3, y de estructuras y extensiones
con código de la capa 4: gestión de dependencias de Spring Boot, procesadores de metadatos y
pistas AOT; nunca un fat jar reempaquetado. Con `quality` exige pruebas propias y cobertura.

Los starters que solo componen dependencias usan `axiz-parent-starter`, que prohíbe fuentes Java.
Los starters con implementación, como los de estructuras y soporte de pruebas, conservan este
parent y sus controles de calidad.
