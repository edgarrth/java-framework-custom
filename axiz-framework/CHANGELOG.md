# Changelog

## [2.1.5](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.1.4...axiz-framework-v2.1.5) (2026-12-15)


### Fixes

* activa la autorremediación de dependencias con Dependabot ([#60](https://github.com/edgarrth/java-framework-custom/issues/60)) ([734fd69](https://github.com/edgarrth/java-framework-custom/commit/734fd69f64c32e29533999a9bfd8c311ffb1aa28))

## [2.1.4](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.1.3...axiz-framework-v2.1.4) (2026-12-11)


### Fixes

* **security:** actualiza klauspost/compress a 1.20.2 en la receta de Ryuk ([0020da7](https://github.com/edgarrth/java-framework-custom/commit/0020da715d4bdbf11c2b347920b8716b78c634b5))
* **security:** actualiza klauspost/compress a 1.20.2 en la receta de Ryuk ([5ccf0d1](https://github.com/edgarrth/java-framework-custom/commit/5ccf0d15c40d2a57d0d4e66f088712113da0d55f))

## [2.1.3](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.1.2...axiz-framework-v2.1.3) (2026-12-11)


### Fixes

* corrige los hallazgos de la revisión de la estabilización del CI ([082fff6](https://github.com/edgarrth/java-framework-custom/commit/082fff6967f84a8ee30c2779c62718afc4fc6d1a))


### Documentation

* versiones vigentes en soporte y ejemplos, y release-please sin archivos eliminados ([3cb4b5e](https://github.com/edgarrth/java-framework-custom/commit/3cb4b5e2e25a91a370ef6f6b367208579e49525d))

## [2.1.2](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.1.1...axiz-framework-v2.1.2) (2026-12-11)


### Fixes

* **build:** el wrapper de Maven extrae la distribución con jar si no hay unzip ([e2b8045](https://github.com/edgarrth/java-framework-custom/commit/e2b804516eebe1b14e550b9b65d0849f4e8da3f3))
* **build:** el wrapper de Maven extrae la distribución con jar si no hay unzip ([d71f407](https://github.com/edgarrth/java-framework-custom/commit/d71f4079e2d7e90ffd21b8ac005c3ec74f6013f1))

## [2.1.1](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.1.0...axiz-framework-v2.1.1) (2026-12-10)


### Fixes

* **codegen:** dimensiona la memoria de los servicios con el consumo medido fuera del heap ([84a4985](https://github.com/edgarrth/java-framework-custom/commit/84a4985c37a240429999cb3b752b853ab71ad8e0)), closes [#23](https://github.com/edgarrth/java-framework-custom/issues/23)
* **platform:** el javaOpts del chart define el tamaño del heap ([dd1dd97](https://github.com/edgarrth/java-framework-custom/commit/dd1dd976f5a01e850768485b3bdea7ca1ab7eaae)), closes [#23](https://github.com/edgarrth/java-framework-custom/issues/23)
* **platform:** heap configurable desde el chart y memoria dimensionada ([6d82f85](https://github.com/edgarrth/java-framework-custom/commit/6d82f85cdb18948dee6c4dfa118fad0ee8e056c3))

## [2.1.0](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.0.2...axiz-framework-v2.1.0) (2026-12-09)


### Features

* **codegen:** omite PIT en los pull requests de los proyectos generados ([4d78bef](https://github.com/edgarrth/java-framework-custom/commit/4d78bef40c84e86642af18b16814a95bc5652002))
* **codegen:** omite PIT en los pull requests de los proyectos generados ([3662d7c](https://github.com/edgarrth/java-framework-custom/commit/3662d7c217b80f20bfebd7cec4869ba6d422ed1c))

## [2.0.2](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.0.1...axiz-framework-v2.0.2) (2026-12-09)


### Fixes

* **demo:** corrige demo-nightly con Gateway API y reduce los tiempos de CI ([99fb7bc](https://github.com/edgarrth/java-framework-custom/commit/99fb7bce4ae137bf9d492cedb0c30525a2c051d2))
* parchea sqlite-libs en la imagen local de Kafka ([f842997](https://github.com/edgarrth/java-framework-custom/commit/f8429973d0dacf1f1bd080e668f802cd5426f0d8))

## [2.0.1](https://github.com/edgarrth/java-framework-custom/compare/axiz-framework-v2.0.0...axiz-framework-v2.0.1) (2026-12-04)


### Fixes

* alinea los consumidores y verifica la API contra la release publicada ([0e25b14](https://github.com/edgarrth/java-framework-custom/commit/0e25b145cb9c48f11973ff896578a4d661298dfc))
* alinear las versiones y verificar la compatibilidad de la API publicada ([ff1e6e9](https://github.com/edgarrth/java-framework-custom/commit/ff1e6e907f6e7385391da77da0bd8f655849d678))
* corrige el empaquetado de release y difiere las cargas Maven ([85edf9b](https://github.com/edgarrth/java-framework-custom/commit/85edf9be1aa47d6cc87a1888208d15ba308a8829))
* genera Javadoc en el classpath y difiere la publicación Maven ([2a97810](https://github.com/edgarrth/java-framework-custom/commit/2a97810f3836138c9456666f513dafb864e17491))

## 2.0.0 (2026-12-04)


### Features

* prepare Axiz 2.0.0 distribution ([53b3f6c](https://github.com/edgarrth/java-framework-custom/commit/53b3f6cc6065e09a908f273a742b1e7f0c2a3fcb))


### Fixes

* actualiza OpenTelemetry en Grafana Tempo para corregir el aviso de seguridad ([8aa6532](https://github.com/edgarrth/java-framework-custom/commit/8aa6532cef87cba13ef8398df9b46918511ac192))
* **ci:** build patched Java bases and preserve native SBOM and JPA encryption ([7500d77](https://github.com/edgarrth/java-framework-custom/commit/7500d7744e656ae8c0a1d8c3c3691c38913ebf44))
* **ci:** repair framework verification, chart checks and native acceptance builds ([1416522](https://github.com/edgarrth/java-framework-custom/commit/14165226c3ad4cb5a9f341093f55afb76b419723))
* **ci:** reparar las verificaciones, los builds nativos y la publicación ([4675e92](https://github.com/edgarrth/java-framework-custom/commit/4675e92a0943d486774ae43bc4464c61b9cedd91))
* corrige la vulnerabilidad de OpenTelemetry en Grafana Tempo ([5526cb2](https://github.com/edgarrth/java-framework-custom/commit/5526cb277d6ed8bf766bfb6de23e1e7c2a38434f))
* **cqrs:** registrar los tipos de comandos y consultas en la imagen nativa ([799a70b](https://github.com/edgarrth/java-framework-custom/commit/799a70b21658ef03887bb8a00d6ec06b38c0d4b9))
* **demo:** probar los servicios nativos con los perfiles de Compose ([8e665f8](https://github.com/edgarrth/java-framework-custom/commit/8e665f82e6310ceeff4b4172c04585b4382482b6))
* **images:** pin attested multi-platform Java runtimes and refresh Grafana inventory ([6224553](https://github.com/edgarrth/java-framework-custom/commit/6224553932b12d13cb4662adeed1f711eed391bb))
* **jpa:** inyectar el cifrador en los conversores creados por Hibernate en AOT ([4700fbb](https://github.com/edgarrth/java-framework-custom/commit/4700fbbba27352fbeaf94316a91b8c8c6fac533f))
* **messaging:** register event payloads during native compilation ([6440089](https://github.com/edgarrth/java-framework-custom/commit/64400893b304d5b548807e69825a682d6fc163d5))
* **native:** discover supported management interfaces before checking HotSpot ([a1618dd](https://github.com/edgarrth/java-framework-custom/commit/a1618dd75fb655c62f2664b4255f86c6ae548865))
* **native:** register cache and persistence metadata and wait for issuer keys ([587c5fc](https://github.com/edgarrth/java-framework-custom/commit/587c5fc33da3d5ece3387af3ba4c9a6b12578d39))
* preserve runtime audit dependencies and patch Java and Grafana images ([5cce14d](https://github.com/edgarrth/java-framework-custom/commit/5cce14daa3a8612248b3dce1742d495664777bf2))
* **r2dbc:** conservar la conversión de fechas de PostgreSQL en GraalVM ([999d62c](https://github.com/edgarrth/java-framework-custom/commit/999d62c10180a21e97d149b5f6b47e0c7641bf22))
* separa el arranque de WireMock de la prueba SOAP ([e7b9af6](https://github.com/edgarrth/java-framework-custom/commit/e7b9af658066703804e562f8b8df2279200fcd28))
* separa el arranque de WireMock de la prueba SOAP ([71fde16](https://github.com/edgarrth/java-framework-custom/commit/71fde16e2cef75f4455f91b095433ca32feb5b9f))
