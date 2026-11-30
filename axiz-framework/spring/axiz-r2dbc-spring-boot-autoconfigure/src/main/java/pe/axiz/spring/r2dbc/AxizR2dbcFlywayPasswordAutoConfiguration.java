package pe.axiz.spring.r2dbc;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.boot.r2dbc.autoconfigure.R2dbcProperties;
import org.springframework.context.annotation.Bean;
import pe.axiz.kit.r2dbc.DatabasePasswordProvider;

/** Con autenticación IAM, Flyway se conecta sobre JDBC con un token propio. */
@AutoConfiguration(
    after = AxizR2dbcPasswordAutoConfiguration.class,
    beforeName = "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration")
@ConditionalOnClass(
    name = {
      "org.flywaydb.core.Flyway",
      "org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer"
    })
@ConditionalOnBean(DatabasePasswordProvider.class)
@EnableConfigurationProperties({FlywayProperties.class, R2dbcProperties.class})
public class AxizR2dbcFlywayPasswordAutoConfiguration {

  @Bean
  FlywayPasswordCustomizer axizFlywayPasswordCustomizer(
      DatabasePasswordProvider passwords, FlywayProperties flyway, R2dbcProperties r2dbc) {
    String username = flyway.getUser() != null ? flyway.getUser() : r2dbc.getUsername();
    return new FlywayPasswordCustomizer(
        passwords, flyway.getUrl(), username == null ? "" : username);
  }
}
