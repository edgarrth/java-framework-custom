package pe.axiz.spring.tokenization.vault.http;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Vistas mínimas de contratos externos; no requieren ambas pilas HTTP en el classpath. */
final class RequestLoggingProperties {
  private RequestLoggingProperties() {}

  /**
   * Configuración externa de Spring MVC.
   *
   * @param logRequestDetails habilita el registro de datos de solicitudes; prohibido en la bóveda
   */
  @ConfigurationProperties("spring.mvc")
  public record Mvc(@DefaultValue("false") boolean logRequestDetails) {}

  /**
   * Configuración externa de codecs reactivos.
   *
   * @param logRequestDetails habilita el registro de datos de solicitudes; prohibido en la bóveda
   */
  @ConfigurationProperties("spring.codec")
  public record Codec(@DefaultValue("false") boolean logRequestDetails) {}
}
