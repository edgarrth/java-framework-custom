package pe.axiz.initializr.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pe.axiz.core.audit.AuditPublisher;
import pe.axiz.core.secrets.SecretNotFoundException;
import pe.axiz.core.secrets.SecretResolver;
import pe.axiz.spring.audit.AxizAuditAutoConfiguration;
import pe.axiz.spring.secrets.AxizSecretsAutoConfiguration;
import pe.axiz.spring.secrets.file.AxizSecretsFileAutoConfiguration;

/** La auditoría productiva usa la clave montada; no degrada a HASH ni a una fuente implícita. */
class MountedAuditSecretTest {
  @TempDir Path secrets;

  private ApplicationContextRunner application() {
    return new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizSecretsFileAutoConfiguration.class,
                AxizSecretsAutoConfiguration.class,
                AxizAuditAutoConfiguration.class))
        .withPropertyValues(
            "spring.application.name=initializr-secrets-test",
            "axiz.config.environment=prod",
            "axiz.secrets.directory=" + secrets,
            "axiz.secrets.environment=false",
            "axiz.audit.mode=SYNC",
            "axiz.audit.integrity.mode=HMAC",
            "axiz.audit.integrity.hmac-secret=audit-hmac-v1",
            "axiz.audit.integrity.hmac-key-id=v1");
  }

  @Test
  void mountedKeyInitializesProductionAudit() throws Exception {
    byte[] key = new byte[32];
    new SecureRandom().nextBytes(key);
    Files.writeString(secrets.resolve("audit-hmac-v1"), Base64.getEncoder().encodeToString(key));
    application()
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(AuditPublisher.class)
                  .doesNotHaveBean("axizEnvironmentSecretSource");
              try (var secret = context.getBean(SecretResolver.class).require("audit-hmac-v1")) {
                assertThat(secret.base64Bytes(32, 1024)).containsExactly(key);
              }
            });
  }

  @Test
  void missingMountedKeyPreventsProductionAudit() {
    application()
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasRootCauseInstanceOf(SecretNotFoundException.class));
  }
}
