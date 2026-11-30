package pe.axiz.spring.redis;

import io.lettuce.core.SslVerifyMode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

/**
 * Valida la configuración final de Lettuce antes de que su fábrica inicialice los clientes nativos.
 */
// Spring instancia la configuración; los BeanPostProcessor de infraestructura deben ser estáticos.
@SuppressWarnings("checkstyle:HideUtilityClassConstructor")
@AutoConfiguration(
    beforeName = "org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration")
@ConditionalOnClass(
    name = "org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory")
@EnableConfigurationProperties({AxizTransportProperties.class, AxizConfigProperties.class})
public class AxizRedisTransportAutoConfiguration {
  @Bean
  static BeanPostProcessor axizRedisTransportGuard(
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
      if (bean instanceof LettuceConnectionFactory factory) {
        if (factory.isRunning())
          throw new IllegalStateException(
              "Validate Redis transport before starting a custom factory");
        var settings = factory.getClientConfiguration();
        transport
            .getObject()
            .data(config.getObject())
            .requireVerified(
                settings.isUseSsl(),
                settings.getVerifyMode() == SslVerifyMode.FULL,
                "Redis Lettuce");
      }
      return bean;
    }

    @Override
    public int getOrder() {
      return Ordered.LOWEST_PRECEDENCE;
    }
  }
}
