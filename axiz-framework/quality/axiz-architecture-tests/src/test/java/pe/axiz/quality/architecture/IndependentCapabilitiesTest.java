package pe.axiz.quality.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import java.util.ArrayList;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import pe.axiz.spring.audit.IndependentAuditResources;
import pe.axiz.spring.jdbc.IndependentJdbcConnections;
import pe.axiz.spring.outbox.AxizOutboxAutoConfiguration;
import pe.axiz.spring.outbox.jdbc.AxizOutboxJdbcAuditConfiguration;
import pe.axiz.spring.outbox.jdbc.AxizOutboxJdbcAutoConfiguration;
import pe.axiz.spring.saga.jdbc.AxizSagaJdbcAutoConfiguration;
import pe.axiz.spring.sequence.jdbc.AxizSequenceJdbcAutoConfiguration;

/** Coexistencia real: la implementación compartida no comparte las reservas físicas. */
class IndependentCapabilitiesTest {
  @Test
  void threeCapabilitiesHaveDistinctPoolsAndCloseOnlyOwnedResources() throws Exception {
    var registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    try (var business = pool("business");
        var dedicated = pool("borrowed")) {
      var owned = new ArrayList<HikariDataSource>();
      for (boolean borrow : new boolean[] {false, true}) {
        var runner =
            new ApplicationContextRunner()
                .withConfiguration(
                    AutoConfigurations.of(
                        AxizSequenceJdbcAutoConfiguration.class,
                        AxizSagaJdbcAutoConfiguration.class,
                        AxizOutboxAutoConfiguration.class,
                        AxizOutboxJdbcAutoConfiguration.class,
                        AxizOutboxJdbcAuditConfiguration.class))
                .withBean(
                    "business",
                    DataSource.class,
                    () -> business,
                    definition -> {
                      definition.setPrimary(true);
                      definition.setDestroyMethodName("");
                    })
                .withBean(
                    PlatformTransactionManager.class,
                    () -> new DataSourceTransactionManager(business))
                .withBean(
                    PrometheusMeterRegistry.class,
                    () -> registry,
                    definition -> definition.setDestroyMethodName(""))
                .withPropertyValues(
                    "axiz.outbox.initialize-schema=ALWAYS", "axiz.outbox.relay.enabled=false");
        if (borrow)
          runner =
              runner.withBean(
                  "axizSequenceDataSource",
                  DataSource.class,
                  () -> dedicated,
                  definition -> definition.setDestroyMethodName(""));
        runner.run(
            context -> {
              assertThat(context).hasNotFailed();
              var sequence =
                  context
                      .getBean("axizSequenceJdbcConnections", IndependentJdbcConnections.class)
                      .connections();
              var saga =
                  context
                      .getBean("axizSagaConnections", IndependentJdbcConnections.class)
                      .connections();
              var audit =
                  context.getBean(IndependentAuditResources.class).writer().transactionResource();
              assertThat(sequence).isNotSameAs(saga).isNotSameAs(audit).isNotSameAs(business);
              assertThat(saga).isNotSameAs(audit).isNotSameAs(business);
              assertThat(audit).isNotSameAs(business);
              if (borrow) assertThat(sequence).isSameAs(dedicated);
              else owned.add((HikariDataSource) sequence);
              owned.add((HikariDataSource) saga);
              owned.add((HikariDataSource) audit);
              // Se retienen conexiones para verificar las series reales, no solo los nombres
              // Micrometer.
              try (var s = sequence.getConnection();
                  var g = saga.getConnection();
                  var a = ((DataSource) audit).getConnection()) {
                assertThat(s.isClosed() || g.isClosed() || a.isClosed()).isFalse();
                String scrape = registry.scrape();
                assertThat(scrape)
                    .contains(
                        "hikaricp_connections_active",
                        "pool=\"business-saga\"",
                        "pool=\"business-audit\"");
                if (!borrow) assertThat(scrape).contains("pool=\"business-sequence\"");
              }
            });
        assertThat(owned).allMatch(HikariDataSource::isClosed);
        assertThat(business.isClosed()).isFalse();
        assertThat(dedicated.isClosed()).isFalse();
      }
    } finally {
      registry.close();
    }
  }

  private static HikariDataSource pool(String name) {
    var config = new HikariConfig();
    config.setJdbcUrl("jdbc:h2:mem:capabilities;DB_CLOSE_DELAY=-1");
    config.setPoolName(name);
    config.setMaximumPoolSize(2);
    config.setMinimumIdle(0);
    return new HikariDataSource(config);
  }
}
