# Política de API pública

La compatibilidad de la API pública se comprueba con
[japicmp](https://siom79.github.io/japicmp/), integrado en el perfil Maven `api-compat`. Cada
módulo se compara con la misma versión ya publicada en GitHub Packages, que se resuelve como una
dependencia Maven normal. Un cambio incompatible a nivel binario o de código fuente rompe el
build.

```bash
./mvnw --bootstrap -B -ntp -Papi-compat -DskipTests verify -Daxiz.api.baseline=2.0.0
```

En un PR o tag, el workflow toma la versión del manifiesto del primer padre del merge. Descarga
los binarios de esa versión desde GitHub Packages y compila el candidato con el sufijo
`-api-check` para que Maven resuelva cada versión por separado. Antes de publicar, comprueba
que el informe de cada JAR del tag anterior identifica la base y el candidato correctos.
Los módulos nuevos empiezan a formar parte de la base en su primera publicación.
