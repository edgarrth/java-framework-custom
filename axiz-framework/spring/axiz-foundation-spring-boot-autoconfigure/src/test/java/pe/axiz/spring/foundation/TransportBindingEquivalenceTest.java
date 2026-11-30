package pe.axiz.spring.foundation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;
import pe.axiz.core.commons.net.DataTransportSecurityPolicy;
import pe.axiz.core.commons.net.TransportSecurityPolicy;
import pe.axiz.spring.config.properties.AxizConfigProperties;

class TransportBindingEquivalenceTest {
  @Test
  void absenceBlankCaseAndStrictConversionRetainThePreviousReaderSemantics() {
    for (String environment : new String[] {"", "local", "test", "ci", "prod", "unknown"}) {
      for (String raw :
          new String[] {"", "true", "false", "TRUE", "False", " true ", "1", "on", "invalid"}) {
        for (boolean http : new boolean[] {true, false}) {
          String key =
              http
                  ? "axiz.transport.allow-plain-http"
                  : "axiz.transport.allow-insecure-data-stores";
          var env =
              new MockEnvironment()
                  .withProperty("axiz.config.environment", environment)
                  .withProperty(key, raw);
          Object previous;
          try {
            previous =
                http
                    ? TransportSecurityPolicy.from(env::getProperty)
                    : DataTransportSecurityPolicy.from(env::getProperty);
          } catch (IllegalArgumentException invalid) {
            assertThrows(
                BindException.class,
                () -> Binder.get(env).bindOrCreate("axiz.transport", AxizTransportProperties.class),
                key + "=" + raw);
            continue;
          }
          var typed = Binder.get(env).bindOrCreate("axiz.transport", AxizTransportProperties.class);
          var config = Binder.get(env).bindOrCreate("axiz.config", AxizConfigProperties.class);
          assertThat(http ? typed.http(config) : typed.data(config)).isEqualTo(previous);
        }
      }
    }
    var empty = new MockEnvironment();
    var typed = Binder.get(empty).bindOrCreate("axiz.transport", AxizTransportProperties.class);
    var config = Binder.get(empty).bindOrCreate("axiz.config", AxizConfigProperties.class);
    assertThat(typed.http(config)).isEqualTo(TransportSecurityPolicy.from(empty::getProperty));
    assertThat(typed.data(config)).isEqualTo(DataTransportSecurityPolicy.from(empty::getProperty));
  }
}
