package pe.axiz.spring.foundation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.env.MockEnvironment;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;

class ConfigurationBindingPrivacyTest {
  private static final String CANARY = "synthetic-credential-never-log";

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void bootstrapFailureDoesNotLeakTheRejectedValueEvenWithDebugLogging(CapturedOutput output) {
    var application = new SpringApplication(Fixture.class, AxizFoundationAutoConfiguration.class);
    application.setWebApplicationType(WebApplicationType.NONE);
    application.setDefaultProperties(
        Map.of(
            "axiz.config.environment",
            "test",
            "axiz.fixture.enabled",
            CANARY,
            "logging.level.org.springframework.boot",
            "DEBUG"));
    application.addListeners(
        (ApplicationListener<ApplicationEnvironmentPreparedEvent>)
            event ->
                ConfigurationBindingPrivacy.binder(event.getEnvironment())
                    .bind("axiz.fixture.enabled", Boolean.class));
    var failure = assertThrows(RuntimeException.class, () -> application.run());
    assertThat(stack(failure)).doesNotContain(CANARY).contains("axiz.fixture.enabled");
    assertThat(output.getAll()).doesNotContain(CANARY).contains("axiz.fixture.enabled");
  }

  @Test
  void bindingAndStartupReportsNeverIncludeRejectedSensitiveValues() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizFoundationAutoConfiguration.class))
        .withUserConfiguration(Fixture.class)
        .withPropertyValues("axiz.fixture.endpoint=https://[" + CANARY)
        .run(
            context -> {
              assertThat(context).hasFailed();
              var error = context.getStartupFailure();
              assertThat(stack(error)).doesNotContain(CANARY).contains("axiz.fixture.endpoint");
              var report = new AxizConfigurationFailureAnalyzer().analyze(error);
              assertThat(report).isNotNull();
              assertThat(report.getDescription() + report.getAction() + stack(report.getCause()))
                  .doesNotContain(CANARY);
            });
    var error =
        assertThrows(
            BindException.class,
            () ->
                Binder.get(
                        new MockEnvironment()
                            .withProperty("axiz.fixture.endpoint", "https://[" + CANARY))
                    .bind(
                        "axiz.fixture",
                        org.springframework.boot.context.properties.bind.Bindable.of(
                            Settings.class),
                        ConfigurationBindingPrivacy.advisor()
                            .apply(
                                org.springframework.boot.context.properties.bind.BindHandler
                                    .DEFAULT)));
    assertThat(stack(error)).doesNotContain(CANARY);
  }

  @Test
  void unrelatedFrameworkBindingIsLeftToBoot() {
    var error =
        assertThrows(
            BindException.class,
            () ->
                Binder.get(new MockEnvironment().withProperty("consumer.flag", "invalid"))
                    .bind("consumer.flag", Boolean.class));
    assertThat(new AxizConfigurationFailureAnalyzer().analyze(error)).isNull();
  }

  private static String stack(Throwable error) {
    var output = new StringWriter();
    error.printStackTrace(new PrintWriter(output));
    return output.toString();
  }

  @ConfigurationProperties("axiz.fixture")
  record Settings(URI endpoint) {}

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(Settings.class)
  static class Fixture {}
}
