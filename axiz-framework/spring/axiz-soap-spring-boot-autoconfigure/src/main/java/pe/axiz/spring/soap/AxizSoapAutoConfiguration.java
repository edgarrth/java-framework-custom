package pe.axiz.spring.soap;

import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.context.annotation.Bean;
import pe.axiz.core.secrets.SecretResolver;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

/**
 * Clientes SOAP con parseo XML seguro, WS-Security, mapeo de faults, enmascaramiento y
 * observaciones.
 */
@AutoConfiguration(
    afterName = {
      "pe.axiz.spring.secrets.AxizSecretsAutoConfiguration",
      "pe.axiz.spring.sensitive.AxizSensitiveAutoConfiguration"
    })
@EnableConfigurationProperties({
  AxizSoapProperties.class,
  AxizTransportProperties.class,
  AxizConfigProperties.class
})
public class AxizSoapAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean
  SoapClients axizSoapClients(
      AxizSoapProperties p,
      ObjectProvider<SecretResolver> secrets,
      ObjectProvider<ObservationRegistry> observations,
      ObjectProvider<Clock> clock,
      AxizTransportProperties transport,
      AxizConfigProperties config,
      ObjectProvider<SslBundles> ssl) {
    return new SoapClients(
        p,
        secrets.getIfAvailable(),
        observations.getIfAvailable(() -> ObservationRegistry.NOOP),
        clock.getIfAvailable(Clock::systemUTC),
        transport.http(config),
        ssl.getIfAvailable());
  }
}
