package pe.axiz.spring.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pe.axiz.core.messaging.PayloadCodec;
import pe.axiz.core.messaging.PayloadException;
import tools.jackson.databind.json.JsonMapper;

class JsonFallbackPolicyTest {
  @Test
  void fallbackHonorsDepthAndDuplicatesWithoutJacksonAutoConfiguration() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizMessagingAutoConfiguration.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertThat(context).hasNotFailed().doesNotHaveBean(JsonMapper.class);
              var codec = context.getBean(PayloadCodec.class);
              for (String json : new String[] {"{\"a\":{\"b\":{\"c\":1}}}", "{\"a\":1,\"a\":2}"})
                assertThrows(
                    PayloadException.class,
                    () -> codec.decode(json.getBytes(StandardCharsets.UTF_8), Map.class));
            });
  }

  @Test
  void donatedTolerantMapperIsCopiedWithoutChangingItsPolicy() {
    var donated = JsonMapper.builder().build();
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizMessagingAutoConfiguration.class))
        .withBean(JsonMapper.class, () -> donated)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              String duplicate = "{\"a\":1,\"a\":2}";
              assertThrows(
                  PayloadException.class,
                  () ->
                      context
                          .getBean(PayloadCodec.class)
                          .decode(duplicate.getBytes(StandardCharsets.UTF_8), Map.class));
              assertThat(donated.readTree(duplicate).get("a").asInt()).isEqualTo(2);
            });
  }
}
