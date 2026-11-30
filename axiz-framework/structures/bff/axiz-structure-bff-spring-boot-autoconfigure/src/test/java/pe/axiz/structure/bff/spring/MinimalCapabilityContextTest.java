package pe.axiz.structure.bff.spring;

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
            // Removing a provider JAR also removes its ServiceLoader declaration.
            new FilteredClassLoader(
                name ->
                    name.startsWith("pe.axiz.spring.web")
                        || name.startsWith("pe.axiz.spring.security")
                        || name.startsWith("pe.axiz.spring.observability")
                        || name.startsWith("pe.axiz.spring.aws")
                        || name.startsWith("pe.axiz.spring.outbox")
                        || name.startsWith("pe.axiz.spring.cache")
                        || name.startsWith("pe.axiz.spring.httpclient")
                        || name.equals(
                            "META-INF/services/io.micrometer.context.ThreadLocalAccessor")))
        .withConfiguration(AutoConfigurations.of(AxizBffAutoConfiguration.class))
        .run(context -> assertThat(context).hasNotFailed());
  }
}
