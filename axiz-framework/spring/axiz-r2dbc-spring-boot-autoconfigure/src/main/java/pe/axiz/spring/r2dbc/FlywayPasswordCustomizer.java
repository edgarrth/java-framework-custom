package pe.axiz.spring.r2dbc;

import java.util.Objects;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import pe.axiz.kit.r2dbc.DatabasePasswordProvider;

/**
 * Entrega a Flyway una conexión JDBC autenticada con un token IAM (la migración se ejecuta una vez
 * en el arranque, holgadamente dentro de la vida útil del token).
 */
public final class FlywayPasswordCustomizer implements FlywayConfigurationCustomizer {

  private final DatabasePasswordProvider passwords;
  private final @Nullable String url;
  private final String username;

  public FlywayPasswordCustomizer(
      DatabasePasswordProvider passwords, @Nullable String url, String username) {
    this.passwords = Objects.requireNonNull(passwords);
    this.url = url;
    this.username = Objects.requireNonNull(username);
  }

  @Override
  public void customize(FluentConfiguration configuration) {
    if (url == null) {
      return;
    }
    configuration.dataSource(url, username, passwords.password().toString());
  }
}
