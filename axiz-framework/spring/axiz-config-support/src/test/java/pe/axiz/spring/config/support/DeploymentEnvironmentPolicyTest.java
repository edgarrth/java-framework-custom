package pe.axiz.spring.config.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DeploymentEnvironmentPolicyTest {
  @Test
  void aDeclaredDeploymentCannotBeChangedByAnotherPropertySource() {
    for (String selected : new String[] {null, "local", "test", "ci", "different"}) {
      var failure =
          assertThrows(
              IllegalStateException.class,
              () -> DeploymentEnvironmentPolicy.verify("prod", selected));
      assertThat(failure).hasMessageContaining("AXIZ_CONFIG_ENVIRONMENT");
    }
    assertThrows(
        IllegalStateException.class, () -> DeploymentEnvironmentPolicy.verify("", "local"));
    var failure =
        assertThrows(
            IllegalStateException.class,
            () -> DeploymentEnvironmentPolicy.verify("synthetic-private-selector", "local"));
    assertThat(failure.getMessage()).doesNotContain("synthetic-private-selector");
  }

  @Test
  void normalizedEquivalentSelectorsAndExplicitDevelopmentRemainAvailable() {
    assertDoesNotThrow(() -> DeploymentEnvironmentPolicy.verify(" PROD ", "prod"));
    assertDoesNotThrow(() -> DeploymentEnvironmentPolicy.verify(null, "local"));
    assertDoesNotThrow(() -> DeploymentEnvironmentPolicy.verify(null, null));
    assertDoesNotThrow(() -> DeploymentEnvironmentPolicy.verify("local", "prod"));
  }
}
