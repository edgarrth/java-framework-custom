package pe.axiz.spring.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.aop.Advisor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class JsonFallbackPolicyTest {
  @Test
  void cacheAndInterceptorFallbacksBothEnforceBoundDepth() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizCacheAutoConfiguration.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertThat(context).hasNotFailed().doesNotHaveBean(JsonMapper.class);
              var codec =
                  (JacksonValueCodec)
                      ReflectionTestUtils.getField(context.getBean(AxizCaches.class), "codec");
              var advice =
                  (AxizCacheableInterceptor)
                      context.getBean("axizCacheableAdvisor", Advisor.class).getAdvice();
              for (JsonMapper mapper : new JsonMapper[] {codec.mapper(), advice.json()})
                assertThrows(
                    JacksonException.class, () -> mapper.readTree("{\"a\":{\"b\":{\"c\":1}}}"));
            });
  }
}
