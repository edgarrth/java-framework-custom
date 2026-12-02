package pe.axiz.spring.config.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.mock.env.MockEnvironment;

class ConfigurationBindingPrivacyTest {
  private static final String CANARY = "synthetic-value-not-for-logs";

  record Endpoint(URI endpoint) {}

  record Limit(int max) {
    Limit {
      if (max < 1) throw new IllegalArgumentException("axiz.limit.max debe ser positivo");
    }
  }

  @Test
  void bootstrapPreservesValidValuesAndMissingDefaults() {
    var binder =
        ConfigurationBindingPrivacy.binder(
            new MockEnvironment().withProperty("axiz.enabled", "true"));
    assertThat(binder.bind("axiz.enabled", Boolean.class).get()).isTrue();
    assertThat(binder.bind("axiz.missing", Boolean.class).orElseGet(() -> false)).isFalse();
  }

  @Test
  void scalarAndNestedFailuresKeepTheKeyAndRemoveRejectedValuesFromTheWholeCauseChain() {
    var binder =
        ConfigurationBindingPrivacy.binder(
            new MockEnvironment()
                .withProperty("axiz.enabled", CANARY)
                .withProperty("axiz.fixture.endpoint", "https://[" + CANARY));
    var scalar =
        assertThrows(BindException.class, () -> binder.bind("axiz.enabled", Boolean.class));
    var nested =
        assertThrows(BindException.class, () -> binder.bind("axiz.fixture", Endpoint.class));
    assertThat(stack(scalar)).contains("axiz.enabled").doesNotContain(CANARY);
    assertThat(stack(nested)).contains("axiz.fixture.endpoint").doesNotContain(CANARY);
  }

  @Test
  void constructorValidationRetainsItsPrecisePropertyMessage() {
    var binder =
        ConfigurationBindingPrivacy.binder(
            new MockEnvironment().withProperty("axiz.limit.max", "0"));
    var failure = assertThrows(BindException.class, () -> binder.bind("axiz.limit", Limit.class));
    assertThat(stack(failure)).contains("axiz.limit.max debe ser positivo");
  }

  @Test
  void unrelatedPropertiesKeepTheConsumersBindingContract() {
    var binder =
        ConfigurationBindingPrivacy.binder(
            new MockEnvironment().withProperty("consumer.flag", CANARY));
    var failure =
        assertThrows(BindException.class, () -> binder.bind("consumer.flag", Boolean.class));
    assertThat(stack(failure)).contains(CANARY);
  }

  private static String stack(Throwable failure) {
    var text = new StringWriter();
    failure.printStackTrace(new PrintWriter(text));
    return text.toString();
  }
}
