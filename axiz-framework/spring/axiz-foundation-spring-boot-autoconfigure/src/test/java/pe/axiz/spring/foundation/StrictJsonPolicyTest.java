package pe.axiz.spring.foundation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.json.JsonMapper;

class StrictJsonPolicyTest {
  private static final String DUPLICATE = "{\"amount\":1,\"amount\":2}";
  private static final String NESTED_DUPLICATE = "{\"nested\":{\"x\":1,\"x\":2}}";
  private static final String DEEP = "{\"a\":{\"b\":{\"c\":1}}}";
  private final ApplicationContextRunner boot =
      new ApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  AxizFoundationAutoConfiguration.class, JacksonAutoConfiguration.class))
          .withPropertyValues("axiz.json.max-nesting-depth=2");

  @Test
  void bootCreatedFactoryUsesBothRestrictions() {
    boot.run(
        ctx -> {
          assertThat(ctx).hasNotFailed();
          JsonMapper mapper = ctx.getBean(JsonMapper.class);
          assertThrows(JacksonException.class, () -> mapper.readTree(DUPLICATE));
          assertThrows(JacksonException.class, () -> mapper.readTree(NESTED_DUPLICATE));
          assertThrows(JacksonException.class, () -> mapper.readTree(DEEP));
        });
  }

  @Test
  void donatedFactoryRetainsItsLimitsAndMapperCustomizerRejectsDuplicates() {
    boot.withUserConfiguration(Donated.class)
        .run(
            ctx -> {
              assertThat(ctx).hasNotFailed();
              JsonMapper mapper = ctx.getBean(JsonMapper.class);
              assertThrows(JacksonException.class, () -> mapper.readTree(DUPLICATE));
              assertThrows(JacksonException.class, () -> mapper.readTree(NESTED_DUPLICATE));
              assertEquals(1, mapper.readTree(DEEP).path("a").path("b").path("c").asInt());
              assertEquals(
                  8, ctx.getBean(JsonFactory.class).streamReadConstraints().getMaxNestingDepth());
            });
  }

  @Test
  void factoryCustomizerAloneDoesNotProtectADonatedFactory() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
        .withUserConfiguration(Donated.class, OnlyFactoryCustomizer.class)
        .run(
            ctx -> {
              assertThat(ctx).hasNotFailed();
              assertEquals(
                  2, ctx.getBean(JsonMapper.class).readTree(DUPLICATE).get("amount").asInt());
            });
  }

  @Test
  void propertiesExistWithoutJacksonAndEachInvalidLimitStopsStartup() {
    var withoutJackson =
        new ApplicationContextRunner()
            .withClassLoader(
                new FilteredClassLoader("tools.jackson", "org.springframework.boot.jackson"))
            .withConfiguration(AutoConfigurations.of(AxizFoundationAutoConfiguration.class));
    withoutJackson.run(
        ctx -> {
          assertThat(ctx).hasNotFailed().hasSingleBean(AxizJsonProperties.class);
          assertEquals(
              new AxizJsonProperties(100, 1048576, 64), ctx.getBean(AxizJsonProperties.class));
        });
    for (String key :
        new String[] {"max-number-length", "max-string-length", "max-nesting-depth"}) {
      for (int invalid : new int[] {0, -1}) {
        withoutJackson
            .withPropertyValues("axiz.json." + key + "=" + invalid)
            .run(
                ctx -> {
                  assertThat(ctx).hasFailed();
                  assertThat(ctx.getStartupFailure()).hasStackTraceContaining("axiz.json." + key);
                });
      }
    }
  }

  @Test
  void fallbackUsesTheBoundPolicyForAllLimits() {
    JsonMapper mapper = StrictJson.mapper(new AxizJsonProperties(2, 3, 2));
    for (String json : new String[] {DUPLICATE, NESTED_DUPLICATE, DEEP, "123", "\"long\""})
      assertThrows(JacksonException.class, () -> mapper.readTree(json), json);
  }

  @Configuration(proxyBeanMethods = false)
  static class Donated {
    @Bean
    JsonFactory donatedFactory() {
      return JsonFactory.builder()
          .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).build())
          .build();
    }
  }

  @Configuration(proxyBeanMethods = false)
  static class OnlyFactoryCustomizer {
    @Bean
    JsonFactoryBuilderCustomizer factoryPolicy() {
      return builder -> StrictJson.harden(builder, new AxizJsonProperties(100, 1048576, 2));
    }
  }
}
