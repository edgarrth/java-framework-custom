package pe.axiz.spring.sensitive;

import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.http.codec.json.JacksonJsonDecoder;
import org.springframework.http.codec.json.JacksonJsonEncoder;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.reactive.config.WebFluxConfigurer;
import pe.axiz.core.commons.Environments;
import pe.axiz.core.sensitive.MaskingPolicy;
import pe.axiz.core.sensitive.ObjectMasker;
import pe.axiz.core.sensitive.OutputChannel;
import pe.axiz.core.sensitive.SensitiveField;
import pe.axiz.core.sensitive.SensitiveKeys;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.StrictJson;
import tools.jackson.databind.json.JsonMapper;

/**
 * Enmascaramiento de datos sensibles en las tres salidas: respuestas de la API (el converter o
 * encoder JSON de las respuestas del servidor), logs y auditoría ({@link ObjectMasker} compartido
 * por los starters de logging y de auditoría). Activo por defecto. Solo se enmascara el canal de
 * respuesta: el {@link JsonMapper} de la aplicación conserva los valores, ya que los eventos, los
 * contextos de saga, las cachés y las llamadas salientes los necesitan.
 */
@AutoConfiguration(
    afterName = {
      "pe.axiz.spring.foundation.AxizFoundationAutoConfiguration",
      "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.sensitive.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizSensitiveProperties.class,
  AxizJsonProperties.class,
  AxizConfigProperties.class
})
public class AxizSensitiveAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean
  MaskingPolicy axizMaskingPolicy(AxizSensitiveProperties p) {
    return new MaskingPolicy(
        Map.of(
            OutputChannel.RESPONSE,
            p.response(),
            OutputChannel.LOG,
            p.log(),
            OutputChannel.AUDIT,
            p.audit()),
        p.fullMaskLevel());
  }

  @Bean
  @ConditionalOnMissingBean
  SensitiveKeys axizSensitiveKeys(AxizSensitiveProperties p) {
    Map<String, SensitiveField> extra = new HashMap<>();
    p.keys().forEach((name, k) -> extra.put(name, new SensitiveField(name, k.level(), k.mask())));
    return SensitiveKeys.withExtra(extra);
  }

  @Bean
  @ConditionalOnMissingBean
  ObjectMasker axizObjectMasker(
      MaskingPolicy policy,
      SensitiveKeys keys,
      AxizSensitiveProperties properties,
      AxizConfigProperties environment) {
    if (!properties.detectPan()) {
      Environments.requireSingleProcess(
          environment.environment(),
          "axiz.sensitive.detect-pan=false",
          "PAN detection enabled",
          "sensitive data detection cannot be disabled in a deployed environment");
    }
    return new ObjectMasker(policy, keys, properties.detectPan());
  }

  /**
   * Mapper con enmascaramiento de las respuestas de la API: el {@link JsonMapper} de la aplicación
   * más {@link SensitiveJacksonModule}. El propio mapper de la aplicación no enmascara, porque
   * también serializa datos que deben conservar sus valores: payloads de eventos, contextos de
   * saga, valores cacheados, resultados idempotentes y los cuerpos de las llamadas salientes.
   */
  static JsonMapper responseMapper(
      ObjectProvider<JsonMapper> mapper, MaskingPolicy policy, AxizJsonProperties jsonPolicy) {
    JsonMapper base = mapper.getIfAvailable(() -> StrictJson.mapper(jsonPolicy));
    return StrictJson.rejectDuplicates(base.rebuild())
        .addModule(new SensitiveJacksonModule(policy))
        .build();
  }

  /**
   * Pila servlet: el converter JSON de las respuestas del servidor enmascara; los converters de
   * cliente no.
   */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
  @ConditionalOnClass(
      name = {
        "tools.jackson.databind.json.JsonMapper",
        "org.springframework.http.converter.json.JacksonJsonHttpMessageConverter",
        "org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer"
      })
  static class ServletResponses {

    /**
     * Se ejecuta después del customizer del converter JSON de Boot (orden 0) y reemplaza su
     * converter.
     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE - 100)
    ServerHttpMessageConvertersCustomizer axizSensitiveResponseConverter(
        ObjectProvider<JsonMapper> mapper, MaskingPolicy policy, AxizJsonProperties jsonPolicy) {
      return builder ->
          builder.withJsonConverter(
              new JacksonJsonHttpMessageConverter(responseMapper(mapper, policy, jsonPolicy)));
    }
  }

  /**
   * Pila reactiva: las respuestas del servidor se enmascaran y las solicitudes rechazan duplicados;
   * los códecs de WebClient no cambian.
   */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  @ConditionalOnClass(
      name = {
        "tools.jackson.databind.json.JsonMapper",
        "org.springframework.web.reactive.config.WebFluxConfigurer"
      })
  static class ReactiveResponses {

    /**
     * Ordenado después del configurador de WebFlux de Boot (orden 0), que aplica los customizers de
     * códecs.
     */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE - 100)
    WebFluxConfigurer axizSensitiveServerCodecs(
        ObjectProvider<JsonMapper> mapper, MaskingPolicy policy, AxizJsonProperties jsonPolicy) {
      return new WebFluxConfigurer() {
        @Override
        public void configureHttpMessageCodecs(ServerCodecConfigurer configurer) {
          var serverMapper = responseMapper(mapper, policy, jsonPolicy);
          configurer.defaultCodecs().jacksonJsonEncoder(new JacksonJsonEncoder(serverMapper));
          // El módulo de máscaras solo modifica serializadores; la lectura conserva los valores.
          configurer.defaultCodecs().jacksonJsonDecoder(new JacksonJsonDecoder(serverMapper));
        }
      };
    }
  }
}
