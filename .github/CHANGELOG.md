# Changelog

## [2.1.4](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.1.3...axiz-workflows-v2.1.4) (2026-12-15)


### Fixes

* activa la autorremediación de dependencias con Dependabot ([#60](https://github.com/edgarrth/java-framework-custom/issues/60)) ([734fd69](https://github.com/edgarrth/java-framework-custom/commit/734fd69f64c32e29533999a9bfd8c311ffb1aa28))

## [2.1.3](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.1.2...axiz-workflows-v2.1.3) (2026-12-11)


### Fixes

* corrige los hallazgos de la revisión de la estabilización del CI ([082fff6](https://github.com/edgarrth/java-framework-custom/commit/082fff6967f84a8ee30c2779c62718afc4fc6d1a))


### Documentation

* describe la verificación nativa real en lugar de pruebas dentro de la imagen nativa ([e7069fd](https://github.com/edgarrth/java-framework-custom/commit/e7069fd9482059b93ea4b8ef18961faab55d294b))
* las reglas de ramas y revisiones describen lo que aplican los rulesets de main ([99d27bd](https://github.com/edgarrth/java-framework-custom/commit/99d27bdfb88085ab03422fbea2a98ca9ba471a61))
* versiones vigentes en soporte y ejemplos, y release-please sin archivos eliminados ([3cb4b5e](https://github.com/edgarrth/java-framework-custom/commit/3cb4b5e2e25a91a370ef6f6b367208579e49525d))

## [2.1.2](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.1.1...axiz-workflows-v2.1.2) (2026-12-11)


### Fixes

* **demo:** estabiliza el nightly de la demo ([1751865](https://github.com/edgarrth/java-framework-custom/commit/17518654c4878c0015ca8846154ac777cb8b3927))
* **demo:** estabiliza el nightly de la demo (DAST de payments-history y prueba nativa de beneficiaries) ([840a649](https://github.com/edgarrth/java-framework-custom/commit/840a6492b2fd750900b5cf54ade830a46583fc3c))

## [2.1.1](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.1.0...axiz-workflows-v2.1.1) (2026-12-10)


### Fixes

* **workflows:** solo un tag de release publica la versión de la imagen y del chart ([ab4af6a](https://github.com/edgarrth/java-framework-custom/commit/ab4af6aa15e4bbe18af99feb2f3084fc86161cc4))
* **workflows:** versiones inmutables y demo sin versión propia ([2f239af](https://github.com/edgarrth/java-framework-custom/commit/2f239af8d5c1462eb767d073f588afc716575110))

## [2.1.0](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.0.2...axiz-workflows-v2.1.0) (2026-12-09)


### Features

* **workflows:** permite omitir PIT en la verificación de los pull requests ([fa90e77](https://github.com/edgarrth/java-framework-custom/commit/fa90e7726d7bdd2b01b61444df130d7161aee829))
* **workflows:** permite omitir PIT en la verificación de los pull requests ([8a0069a](https://github.com/edgarrth/java-framework-custom/commit/8a0069a9f4766dda48e31a8071da62bd58af2859))

## [2.0.2](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.0.1...axiz-workflows-v2.0.2) (2026-12-09)


### Fixes

* **demo:** corrige demo-nightly con Gateway API y reduce los tiempos de CI ([99fb7bc](https://github.com/edgarrth/java-framework-custom/commit/99fb7bce4ae137bf9d492cedb0c30525a2c051d2))
* **demo:** termina TLS en el Gateway de kind para el DAST de payments-ux ([2741e91](https://github.com/edgarrth/java-framework-custom/commit/2741e9190df4332124ed2e5c9f19d5c8ae4ece79))
* **demo:** TLS en el Gateway de kind y memoria de payments-history para el DAST ([4e25e5d](https://github.com/edgarrth/java-framework-custom/commit/4e25e5d2400a25c9f00aa0b9852a14b8b09f6484))
* parchea sqlite-libs en la imagen local de Kafka ([f842997](https://github.com/edgarrth/java-framework-custom/commit/f8429973d0dacf1f1bd080e668f802cd5426f0d8))

## [2.0.1](https://github.com/edgarrth/java-framework-custom/compare/axiz-workflows-v2.0.0...axiz-workflows-v2.0.1) (2026-12-04)


### Fixes

* alinea los consumidores y verifica la API contra la release publicada ([0e25b14](https://github.com/edgarrth/java-framework-custom/commit/0e25b145cb9c48f11973ff896578a4d661298dfc))
* alinear las versiones y verificar la compatibilidad de la API publicada ([ff1e6e9](https://github.com/edgarrth/java-framework-custom/commit/ff1e6e907f6e7385391da77da0bd8f655849d678))
* corrige el empaquetado de release y difiere las cargas Maven ([85edf9b](https://github.com/edgarrth/java-framework-custom/commit/85edf9be1aa47d6cc87a1888208d15ba308a8829))
* genera Javadoc en el classpath y difiere la publicación Maven ([2a97810](https://github.com/edgarrth/java-framework-custom/commit/2a97810f3836138c9456666f513dafb864e17491))
* recupera desde el tag los paquetes Maven ausentes y verifica su procedencia ([c833119](https://github.com/edgarrth/java-framework-custom/commit/c8331194975531ba8bcd648e640c6079fd63c3f5))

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
* ensure policy checks can resolve mkdocs in isolated venv ([83b8471](https://github.com/edgarrth/java-framework-custom/commit/83b8471030515ee0e103a6dca9442ef0e11077d6))
* **images:** pin attested multi-platform Java runtimes and refresh Grafana inventory ([6224553](https://github.com/edgarrth/java-framework-custom/commit/6224553932b12d13cb4662adeed1f711eed391bb))
* **messaging:** register event payloads during native compilation ([6440089](https://github.com/edgarrth/java-framework-custom/commit/64400893b304d5b548807e69825a682d6fc163d5))
* **native:** discover supported management interfaces before checking HotSpot ([a1618dd](https://github.com/edgarrth/java-framework-custom/commit/a1618dd75fb655c62f2664b4255f86c6ae548865))
* preserve runtime audit dependencies and patch Java and Grafana images ([5cce14d](https://github.com/edgarrth/java-framework-custom/commit/5cce14daa3a8612248b3dce1742d495664777bf2))
* resolve policy console tools from the isolated Python environment ([b259c82](https://github.com/edgarrth/java-framework-custom/commit/b259c828e4cbae013ac7ceff5ee4def955faf3ea))
* validate release setup and preserve workflow diagnostics ([4d45c6a](https://github.com/edgarrth/java-framework-custom/commit/4d45c6adfef7bc63e067d00f00a253652c2df494))
