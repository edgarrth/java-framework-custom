package pe.axiz.spring.foundation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class StrictJsonTest {
  @Test
  void bootMapperRejectsDuplicatesWithoutWebAndHonorsLimits() {
    new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizFoundationAutoConfiguration.class, JacksonAutoConfiguration.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertNull(context.getStartupFailure());
              JsonMapper mapper = context.getBean(JsonMapper.class);
              for (String value :
                  new String[] {
                    "{\"amount\":1,\"amount\":9}",
                    "{\"x\":{\"v\":1,\"v\":2}}",
                    "{\"a\":{\"b\":{\"c\":1}}}"
                  }) assertThrows(JacksonException.class, () -> mapper.readTree(value));
              assertEquals(1, mapper.readTree("{\"amount\":1}").get("amount").asInt());
            });
  }

  @Test
  void foundationDoesNotRequireJackson() {
    new ApplicationContextRunner()
        .withClassLoader(
            new FilteredClassLoader("tools.jackson", "org.springframework.boot.jackson"))
        .withConfiguration(AutoConfigurations.of(AxizFoundationAutoConfiguration.class))
        .run(context -> assertNull(context.getStartupFailure()));
  }

  @Test
  void foundationDoesNotRequireBootJacksonIntegrationWhenOnlyJacksonIsInstalled() {
    new ApplicationContextRunner()
        .withClassLoader(new FilteredClassLoader("org.springframework.boot.jackson"))
        .withConfiguration(AutoConfigurations.of(AxizFoundationAutoConfiguration.class))
        .run(context -> assertNull(context.getStartupFailure()));
  }

  @Test
  void fallbackMapperRejectsDuplicatesAndValidatesLimits() {
    assertThrows(
        JacksonException.class,
        () ->
            StrictJson.mapper(new AxizJsonProperties(100, 1048576, 64))
                .readTree("{\"a\":1,\"a\":2}"));
    assertThrows(
        IllegalArgumentException.class,
        () -> StrictJson.constraints(new AxizJsonProperties(0, 1, 1)));
    assertThrows(
        IllegalArgumentException.class,
        () -> StrictJson.constraints(new AxizJsonProperties(1, 0, 1)));
    assertThrows(
        IllegalArgumentException.class,
        () -> StrictJson.constraints(new AxizJsonProperties(1, 1, 0)));
  }
}
