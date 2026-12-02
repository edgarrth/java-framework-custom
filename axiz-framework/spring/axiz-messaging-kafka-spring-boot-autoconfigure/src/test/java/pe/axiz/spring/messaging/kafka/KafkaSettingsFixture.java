package pe.axiz.spring.messaging.kafka;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.core.env.Environment;
import pe.axiz.spring.config.properties.ApplicationIdentityProperties;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

final class KafkaSettingsFixture {
  private KafkaSettingsFixture() {}

  static AxizMessagingKafkaAutoConfiguration.KafkaSettings settings(Environment env) {
    Binder binder = Binder.get(env);
    return new AxizMessagingKafkaAutoConfiguration()
        .axizMessagingKafkaSettings(
            binder.bindOrCreate("spring.kafka", KafkaProperties.class),
            binder.bindOrCreate("spring.application", ApplicationIdentityProperties.class),
            binder.bindOrCreate("axiz.config", AxizConfigProperties.class),
            binder.bindOrCreate("axiz.transport", AxizTransportProperties.class));
  }
}
