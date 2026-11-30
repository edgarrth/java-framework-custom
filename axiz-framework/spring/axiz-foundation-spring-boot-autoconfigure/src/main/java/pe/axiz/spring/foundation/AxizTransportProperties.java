package pe.axiz.spring.foundation;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import pe.axiz.core.commons.net.DataTransportSecurityPolicy;
import pe.axiz.core.commons.net.TransportSecurityPolicy;
import pe.axiz.spring.config.properties.AxizConfigProperties;

/**
 * Excepciones explícitas de transporte. La política conserva la conversión estricta de true/false.
 *
 * @param allowPlainHttp excepción HTTP; ausencia conserva la política segura o la selección
 *     explícita del proceso
 * @param allowInsecureDataStores excepción TLS de almacenes; ausencia equivale a false
 */
@ConfigurationProperties("axiz.transport")
public record AxizTransportProperties(
    @Nullable String allowPlainHttp, @Nullable String allowInsecureDataStores) {
  public AxizTransportProperties {
    TransportSecurityPolicy.from(
        key -> key.equals(TransportSecurityPolicy.SETTING) ? allowPlainHttp : null);
    DataTransportSecurityPolicy.from(
        key ->
            key.equals("axiz.transport.allow-insecure-data-stores")
                ? allowInsecureDataStores
                : null);
  }

  /** Mantiene la precedencia de contexto sobre las opciones de proceso para HTTP. */
  public TransportSecurityPolicy http(AxizConfigProperties config) {
    return TransportSecurityPolicy.from(
        key ->
            switch (key) {
              case "axiz.config.environment" -> config.environment();
              case TransportSecurityPolicy.SETTING -> allowPlainHttp;
              default -> null;
            });
  }

  /** La excepción de almacenes solo procede del contexto de configuración. */
  public DataTransportSecurityPolicy data(AxizConfigProperties config) {
    return DataTransportSecurityPolicy.from(
        key ->
            switch (key) {
              case "axiz.config.environment" -> config.environment();
              case "axiz.transport.allow-insecure-data-stores" -> allowInsecureDataStores;
              default -> null;
            });
  }
}
