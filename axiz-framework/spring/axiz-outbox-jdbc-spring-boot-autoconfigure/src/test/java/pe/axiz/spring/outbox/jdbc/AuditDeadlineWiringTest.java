package pe.axiz.spring.outbox.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.spring.audit.IndependentAuditResources;
import pe.axiz.spring.outbox.AxizOutboxAutoConfiguration;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;

class AuditDeadlineWiringTest {
  @Test
  void commonBudgetReachesBothJdbcConnectionReservations() {
    var database = new JdbcDataSource();
    database.setURL("jdbc:h2:mem:audit-deadline-wiring;DB_CLOSE_DELAY=-1");
    var business = new ObservedDataSource(database);
    var dedicated = new ObservedDataSource(database);
    new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizOutboxAutoConfiguration.class,
                AxizOutboxJdbcAutoConfiguration.class,
                AxizOutboxJdbcAuditConfiguration.class))
        .withBean("dataSource", DataSource.class, () -> business, bean -> bean.setPrimary(true))
        .withBean("axizAuditDataSource", DataSource.class, () -> dedicated)
        .withBean(
            PlatformTransactionManager.class, () -> new DataSourceTransactionManager(business))
        .withPropertyValues(
            "axiz.outbox.initialize-schema=ALWAYS",
            "axiz.outbox.relay.enabled=false",
            "axiz.outbox.table=deadline_outbox",
            "axiz.outbox.audit-chain-table=deadline_chain",
            "axiz.outbox.audit-statement-timeout=7s")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(AxizOutboxStoreProperties.class);
              context.getBean(AuditChainState.class).checkpoint("business");
              context.getBean(IndependentAuditResources.class).state().checkpoint("independent");
              for (var source : List.of(business, dedicated)) {
                assertThat(source.auditStatements).hasSize(1);
                verify(source.auditStatements.getFirst()).setQueryTimeout(7);
              }
            });
  }

  /** Observa el contrato JDBC público; las sentencias se ejecutan en H2. */
  private static final class ObservedDataSource extends DelegatingDataSource {
    private final List<PreparedStatement> auditStatements = new ArrayList<>();

    private ObservedDataSource(DataSource delegate) {
      super(delegate);
    }

    @Override
    public Connection getConnection() throws SQLException {
      var connection = spy(super.getConnection());
      doAnswer(
              invocation -> {
                var statement = spy((PreparedStatement) invocation.callRealMethod());
                if (((String) invocation.getArgument(0)).contains("FROM deadline_chain"))
                  auditStatements.add(statement);
                return statement;
              })
          .when(connection)
          .prepareStatement(anyString());
      return connection;
    }
  }
}
