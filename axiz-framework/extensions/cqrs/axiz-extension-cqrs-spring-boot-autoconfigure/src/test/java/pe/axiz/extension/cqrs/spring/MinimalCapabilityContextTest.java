package pe.axiz.extension.cqrs.spring;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MinimalCapabilityContextTest {
  @Test
  void structureDoesNotRequireUnrelatedCapabilityAutoConfigurations() {
    new ApplicationContextRunner()
        .withClassLoader(
            new FilteredClassLoader(
                "pe.axiz.spring.web",
                "pe.axiz.spring.security",
                "pe.axiz.spring.observability",
                "pe.axiz.spring.aws",
                "pe.axiz.spring.outbox",
                "pe.axiz.spring.cache",
                "pe.axiz.spring.httpclient"))
        .withConfiguration(
            AutoConfigurations.of(
                AxizCqrsAutoConfiguration.class, AxizReactiveCqrsAutoConfiguration.class))
        .run(context -> assertThat(context).hasNotFailed());
  }
}
