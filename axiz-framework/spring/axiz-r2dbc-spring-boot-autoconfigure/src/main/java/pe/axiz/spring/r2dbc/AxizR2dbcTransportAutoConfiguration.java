package pe.axiz.spring.r2dbc;

import io.r2dbc.spi.ConnectionFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.r2dbc.ConnectionFactoryDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

/**
 * Protege las opciones R2DBC completadas antes del uso de la fábrica gestionada, con independencia
 * de IAM.
 */
@AutoConfiguration(
    beforeName = "org.springframework.boot.r2dbc.autoconfigure.R2dbcAutoConfiguration")
@ConditionalOnClass(name = "io.r2dbc.spi.ConnectionFactory")
@EnableConfigurationProperties({AxizTransportProperties.class, AxizConfigProperties.class})
public class AxizR2dbcTransportAutoConfiguration {
  @Bean
  @Order(Ordered.LOWEST_PRECEDENCE)
  ConnectionFactoryDecorator axizR2dbcTransportValidation(
      ObjectProvider<AxizTransportProperties> transport,
      ObjectProvider<AxizConfigProperties> config) {
    return factory -> {
      R2dbcTransportSecurity.validate(factory, transport.getObject().data(config.getObject()));
      return factory;
    };
  }

  @Bean
  static BeanPostProcessor axizR2dbcFactoryValidation(
      ObjectProvider<AxizTransportProperties> transport,
      ObjectProvider<AxizConfigProperties> config) {
    return new BeanPostProcessor() {
      @Override
      public Object postProcessBeforeInitialization(Object bean, String name) {
        if (bean instanceof ConnectionFactory factory)
          R2dbcTransportSecurity.validate(factory, transport.getObject().data(config.getObject()));
        return bean;
      }
    };
  }
}
