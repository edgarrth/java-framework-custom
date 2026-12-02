package pe.axiz.spring.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.management.HeapDumpWebEndpoint;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

class HeapDumpGuardInitializerTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withInitializer(new HeapDumpGuardInitializer())
          .withPropertyValues("axiz.config.environment=prod");

  @Test
  void rejectsAPropertySourceReadAfterEnvironmentPostProcessors() {
    runner
        .withUserConfiguration(LateConfiguration.class)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure()).hasMessageContaining("heapdump");
            });
  }

  @Test
  void rejectsAnEndpointBeanEvenWhenPropertiesDoNotRequestIt() {
    runner
        .withBean(HeapDumpWebEndpoint.class, HeapDumpWebEndpoint::new)
        .run(
            context -> {
              assertThat(context).hasFailed();
              assertThat(context.getStartupFailure()).hasMessageContaining("HeapDumpWebEndpoint");
            });
  }

  @Test
  void absenceOfActuatorDoesNotMakeItMandatoryAndDevelopmentRemainsExplicit() {
    runner
        .withClassLoader(new FilteredClassLoader("org.springframework.boot.actuate"))
        .run(context -> assertThat(context).hasNotFailed());
    runner
        .withPropertyValues("axiz.config.environment=local")
        .withUserConfiguration(LateConfiguration.class)
        .withBean(HeapDumpWebEndpoint.class, HeapDumpWebEndpoint::new)
        .run(context -> assertThat(context).hasNotFailed());
    runner.run(context -> assertThat(context).hasNotFailed());
  }

  @Configuration(proxyBeanMethods = false)
  @PropertySource("classpath:heapdump-late.properties")
  static class LateConfiguration {}
}
