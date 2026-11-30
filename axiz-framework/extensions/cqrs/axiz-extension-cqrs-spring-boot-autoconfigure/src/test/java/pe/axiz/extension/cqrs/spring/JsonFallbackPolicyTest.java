package pe.axiz.extension.cqrs.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import pe.axiz.core.idempotency.AsyncIdempotencyService;
import pe.axiz.core.idempotency.IdempotencyService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class JsonFallbackPolicyTest {
  @Test
  void imperativeAndReactiveIdempotencyFallbacksReceiveTheBoundPolicy() {
    new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizCqrsAutoConfiguration.class, AxizReactiveCqrsAutoConfiguration.class))
        .withBean(IdempotencyService.class, () -> mock(IdempotencyService.class))
        .withBean(AsyncIdempotencyService.class, () -> mock(AsyncIdempotencyService.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertThat(context).hasNotFailed().doesNotHaveBean(JsonMapper.class);
              for (Object behavior :
                  new Object[] {
                    context.getBean(IdempotencyBehavior.class),
                    context.getBean(ReactiveBehaviors.Idempotency.class)
                  }) {
                var mapper = (JsonMapper) ReflectionTestUtils.getField(behavior, "mapper");
                assertThrows(
                    JacksonException.class, () -> mapper.readTree("{\"a\":{\"b\":{\"c\":1}}}"));
              }
            });
  }
}
