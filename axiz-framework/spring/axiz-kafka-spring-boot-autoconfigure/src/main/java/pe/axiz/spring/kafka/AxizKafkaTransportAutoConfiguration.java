package pe.axiz.spring.kafka;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.ProducerFactory;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

/**
 * Comprueba las fábricas gestionadas después de los customizers de Boot y antes de que inicialicen
 * los clientes.
 */
// Spring instancia la configuración; los BeanPostProcessor de infraestructura deben ser estáticos.
@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
@AutoConfiguration(
    beforeName = "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration")
@ConditionalOnClass(name = "org.springframework.kafka.core.KafkaTemplate")
@EnableConfigurationProperties({AxizTransportProperties.class, AxizConfigProperties.class})
public class AxizKafkaTransportAutoConfiguration {
  @Bean
  static BeanPostProcessor axizKafkaTransportGuard(
      ObjectProvider<AxizTransportProperties> transport,
      ObjectProvider<AxizConfigProperties> config) {
    return new Guard(transport, config);
  }

  private record Guard(
      ObjectProvider<AxizTransportProperties> transport,
      ObjectProvider<AxizConfigProperties> config)
      implements BeanPostProcessor, Ordered {
    @Override
    public Object postProcessBeforeInitialization(Object bean, String name) {
      if (!(bean instanceof ProducerFactory<?, ?>
          || bean instanceof ConsumerFactory<?, ?>
          || bean instanceof KafkaAdmin)) return bean;
      var policy = transport.getObject().data(config.getObject());
      if (bean instanceof ProducerFactory<?, ?> producer)
        KafkaTransportSecurity.validate(producer.getConfigurationProperties(), policy);
      if (bean instanceof ConsumerFactory<?, ?> consumer)
        KafkaTransportSecurity.validate(consumer.getConfigurationProperties(), policy);
      if (bean instanceof KafkaAdmin admin)
        KafkaTransportSecurity.validate(admin.getConfigurationProperties(), policy);
      return bean;
    }

    @Override
    public int getOrder() {
      return Ordered.LOWEST_PRECEDENCE;
    }
  }
}
