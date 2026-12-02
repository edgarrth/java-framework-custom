package pe.axiz.spring.httpclient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class JsonFallbackPolicyTest {
  @Test
  void restAndWebClientFallbacksReceiveTheBoundPolicy() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizHttpClientAutoConfiguration.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertThat(context).hasNotFailed().doesNotHaveBean(JsonMapper.class);
              for (Object clients :
                  new Object[] {
                    context.getBean(AxizHttpClients.class), context.getBean(AxizWebClients.class)
                  }) {
                var supplier = (Supplier<?>) ReflectionTestUtils.getField(clients, "mappers");
                var mapper = (JsonMapper) supplier.get();
                assertThrows(
                    JacksonException.class, () -> mapper.readTree("{\"a\":{\"b\":{\"c\":1}}}"));
              }
            });
  }
}
