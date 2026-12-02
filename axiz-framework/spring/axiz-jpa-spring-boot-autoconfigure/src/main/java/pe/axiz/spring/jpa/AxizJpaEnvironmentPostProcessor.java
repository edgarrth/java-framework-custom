package pe.axiz.spring.jpa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import pe.axiz.core.commons.Environments;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;

/**
 * Valores por defecto de JPA y del pool; los cambios de esquema en producción requieren migraciones
 * explícitas.
 */
public class AxizJpaEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

  static final String SOURCE = "axizJpaDefaults";
  private static final List<String> FORBIDDEN_DDL = List.of("create", "create-drop", "update");
  private static final List<String> SENSITIVE_LOGGERS =
      List.of(
          "org.hibernate.SQL",
          "org.hibernate.SQL_SLOW",
          "org.hibernate.orm.jdbc",
          "org.hibernate.orm.jdbc.bind",
          "org.hibernate.orm.jdbc.extract",
          "org.hibernate.orm.jdbc.error",
          "org.hibernate.orm.jdbc.batch",
          "org.hibernate.engine.jdbc.spi.SqlExceptionHelper");

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
    env.getPropertySources().remove(SOURCE);
    Map<String, Object> d = new LinkedHashMap<>();
    d.put("spring.jpa.open-in-view", "false");
    d.put("spring.jpa.show-sql", "false");
    d.put("spring.jpa.properties.hibernate.show_sql", "false");
    SENSITIVE_LOGGERS.forEach(logger -> d.put("logging.level." + logger, "OFF"));
    d.put("spring.jpa.hibernate.ddl-auto", "validate");
    d.put("spring.jpa.properties.hibernate.jdbc.time_zone", "UTC");
    d.put("spring.jpa.properties.hibernate.jdbc.batch_size", "50");
    d.put("spring.jpa.properties.hibernate.order_inserts", "true");
    d.put("spring.jpa.properties.hibernate.order_updates", "true");
    d.put("spring.jpa.properties.hibernate.query.fail_on_pagination_over_collection_fetch", "true");
    d.put("spring.jpa.properties.hibernate.query.in_clause_parameter_padding", "true");
    d.put("spring.flyway.locations", "classpath:db/migration");
    d.put("spring.datasource.hikari.maximum-pool-size", "20");
    String jdbcUrl =
        ConfigurationBindingPrivacy.binder(env)
            .bind("spring.datasource.url", String.class)
            .orElseGet(() -> "");
    if (jdbcUrl.startsWith("jdbc:postgresql:"))
      d.put("spring.datasource.hikari.data-source-properties.sslmode", "verify-full");
    String flywayUrl =
        ConfigurationBindingPrivacy.binder(env)
            .bind("spring.flyway.url", String.class)
            .orElseGet(() -> jdbcUrl);
    if (flywayUrl.startsWith("jdbc:postgresql:"))
      d.put("spring.flyway.jdbc-properties.sslmode", "verify-full");
    env.getPropertySources().addLast(new MapPropertySource(SOURCE, d));
    verifyDdl(env);
    verifyLogging(env);
  }

  private static void verifyLogging(ConfigurableEnvironment env) {
    if (Environments.allowsInMemoryState(
        ConfigurationBindingPrivacy.binder(env)
            .bind("axiz.config.environment", String.class)
            .orElse(null))) return;
    if (ConfigurationBindingPrivacy.binder(env)
            .bind("spring.jpa.show-sql", Boolean.class)
            .orElseGet(() -> false)
        || ConfigurationBindingPrivacy.binder(env)
            .bind("spring.jpa.properties.hibernate.show-sql", Boolean.class)
            .orElseGet(() -> false)) {
      throw new IllegalStateException("Hibernate SQL output is forbidden in deployed environments");
    }
    var levels =
        ConfigurationBindingPrivacy.binder(env)
            .bind("logging.level", Bindable.mapOf(String.class, String.class))
            .orElseGet(Map::of);
    for (String logger : SENSITIVE_LOGGERS) {
      if (!"OFF".equalsIgnoreCase(levels.getOrDefault(logger, "OFF"))) {
        throw new IllegalStateException(
            "logging.level."
                + logger
                + " must be OFF: SQL and driver errors can contain sensitive values");
      }
    }
  }

  static void verifyDdl(ConfigurableEnvironment env) {
    String ddl =
        ConfigurationBindingPrivacy.binder(env)
            .bind("spring.jpa.hibernate.ddl-auto", String.class)
            .orElseGet(() -> "validate")
            .toLowerCase(Locale.ROOT);
    boolean local =
        Environments.allowsInMemoryState(
            ConfigurationBindingPrivacy.binder(env)
                .bind("axiz.config.environment", String.class)
                .orElse(null));
    if (!local && FORBIDDEN_DDL.contains(ddl)) {
      throw new IllegalStateException(
          "spring.jpa.hibernate.ddl-auto="
              + ddl
              + " is only allowed with axiz.config.environment=local, test or ci; use Flyway"
              + " migrations and ddl-auto=validate");
    }
  }

  @Override
  public int getOrder() {
    return Ordered.LOWEST_PRECEDENCE;
  }
}
