package pe.axiz.quality.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import pe.axiz.spring.audit.AxizAuditProperties;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import pe.axiz.spring.saga.jdbc.AxizSagaJdbcProperties;
import pe.axiz.spring.sequence.AxizSequenceProperties;

class IndependentPoolBindingTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(Properties.class);

  @Test
  void defaultsAndPartialOverridesApplyIndependentlyToEveryCapability() {
    runner.run(
        context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(AxizSequenceProperties.class).pool())
              .isEqualTo(new IndependentPoolPolicy(2, Duration.ofSeconds(5)));
          assertThat(context.getBean(AxizAuditProperties.class).pool())
              .isEqualTo(new IndependentPoolPolicy(2, Duration.ofSeconds(5)));
          assertThat(context.getBean(AxizSagaJdbcProperties.class).pool())
              .isEqualTo(new IndependentPoolPolicy(2, Duration.ofSeconds(5)));
        });
    for (String capability : new String[] {"sequence", "saga", "audit"}) {
      for (boolean size : new boolean[] {true, false}) {
        runner
            .withPropertyValues(
                "axiz." + capability + ".pool." + (size ? "max-size=7" : "acquire-timeout=700ms"))
            .run(
                context -> {
                  assertThat(context).hasNotFailed();
                  IndependentPoolPolicy policy =
                      switch (capability) {
                        case "sequence" -> context.getBean(AxizSequenceProperties.class).pool();
                        case "saga" -> context.getBean(AxizSagaJdbcProperties.class).pool();
                        default -> context.getBean(AxizAuditProperties.class).pool();
                      };
                  assertThat(policy)
                      .isEqualTo(
                          new IndependentPoolPolicy(
                              size ? 7 : 2, size ? Duration.ofSeconds(5) : Duration.ofMillis(700)));
                });
      }
      for (String invalid : new String[] {"max-size=0", "max-size=33", "acquire-timeout=249ms"}) {
        runner
            .withPropertyValues("axiz." + capability + ".pool." + invalid)
            .run(
                context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure())
                      .hasStackTraceContaining("axiz." + capability);
                });
      }
    }
    for (String invalid : new String[] {"0s", "-1s", "61s"}) {
      runner
          .withPropertyValues("axiz.saga.statement-timeout=" + invalid)
          .run(
              context -> {
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure())
                    .hasStackTraceContaining("axiz.saga.statement-timeout");
              });
    }
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties({
    AxizSequenceProperties.class,
    AxizAuditProperties.class,
    AxizSagaJdbcProperties.class
  })
  static class Properties {}
}
