package pe.axiz.spring.r2dbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import pe.axiz.kit.r2dbc.DatabasePasswordProvider;

/**
 * La migración de arranque se autentica con un token IAM nuevo, nunca con una contraseña
 * almacenada.
 */
class FlywayPasswordCustomizerTest {

  /** Registra las credenciales JDBC que recibe Flyway, sin abrir una conexión. */
  static final class RecordingConfiguration extends FluentConfiguration {
    @Nullable List<String> credentials;

    @Override
    public FluentConfiguration dataSource(String url, String user, String password) {
      credentials = new ArrayList<>(List.of(url, user, password));
      return this;
    }
  }

  @Test
  void theMigrationUsesTheFlywayUserAndAFreshToken() {
    int[] issued = {0};
    DatabasePasswordProvider tokens = () -> "token-" + ++issued[0];
    MockEnvironment env =
        new MockEnvironment()
            .withProperty("spring.flyway.url", "jdbc:postgresql://db/payments")
            .withProperty("spring.flyway.user", "migrator")
            .withProperty("spring.r2dbc.username", "app");
    RecordingConfiguration configuration = new RecordingConfiguration();
    new FlywayPasswordCustomizer(tokens, "jdbc:postgresql://db/payments", "migrator")
        .customize(configuration);
    assertEquals(
        List.of("jdbc:postgresql://db/payments", "migrator", "token-1"), configuration.credentials);
  }

  @Test
  void withoutAFlywayUserTheR2dbcUserIsReused() {
    MockEnvironment env =
        new MockEnvironment()
            .withProperty("spring.flyway.url", "jdbc:postgresql://db/payments")
            .withProperty("spring.r2dbc.username", "app");
    RecordingConfiguration configuration = new RecordingConfiguration();
    new FlywayPasswordCustomizer(() -> "token", "jdbc:postgresql://db/payments", "app")
        .customize(configuration);
    assertEquals(
        List.of("jdbc:postgresql://db/payments", "app", "token"), configuration.credentials);
  }

  @Test
  void withoutAJdbcUrlFlywayKeepsItsOwnDataSource() {
    RecordingConfiguration configuration = new RecordingConfiguration();
    new FlywayPasswordCustomizer(() -> "token", null, "").customize(configuration);
    assertNull(configuration.credentials);
  }

  @Test
  void theCustomizerExistsOnlyWithADynamicPasswordProvider() {
    ApplicationContextRunner runner =
        new ApplicationContextRunner()
            .withPropertyValues("axiz.r2dbc.encryption-context=account.number")
            .withConfiguration(
                AutoConfigurations.of(AxizR2dbcFlywayPasswordAutoConfiguration.class));
    runner
        .withBean(DatabasePasswordProvider.class, () -> () -> "token")
        .withPropertyValues("axiz.r2dbc.password-mode=dynamic")
        .run(ctx -> assertThat(ctx).hasSingleBean(FlywayPasswordCustomizer.class));
    runner
        .withBean(DatabasePasswordProvider.class, () -> () -> "token")
        .run(ctx -> assertThat(ctx).hasSingleBean(FlywayPasswordCustomizer.class));
    runner
        .withPropertyValues("axiz.r2dbc.password-mode=dynamic")
        .run(ctx -> assertThat(ctx).doesNotHaveBean(FlywayPasswordCustomizer.class));
  }
}
