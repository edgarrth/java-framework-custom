package pe.axiz.spring.outbox.jdbc;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import pe.axiz.adapter.outbox.jdbc.Dialect;
import pe.axiz.adapter.outbox.jdbc.JdbcAuditChainState;
import pe.axiz.adapter.outbox.jdbc.JdbcOutboxStore;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.core.crypto.PayloadProtector;
import pe.axiz.core.outbox.OutboxStore;
import pe.axiz.core.outbox.OutboxWriteTracing;
import pe.axiz.core.outbox.OutboxWriter;
import pe.axiz.spring.audit.AxizAuditProperties;
import pe.axiz.spring.audit.IndependentAuditResources;
import pe.axiz.spring.jdbc.IndependentJdbcConnections;
import pe.axiz.spring.jdbc.SchemaInitializer;
import pe.axiz.spring.jdbc.SpringConnectionProvider;
import pe.axiz.spring.jdbc.SpringTransactionRunner;
import pe.axiz.spring.jdbc.SqlDialects;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;

/** Integra auditoría independiente cuando ambas capacidades están instaladas. */
@AutoConfiguration(
    after = AxizOutboxJdbcAutoConfiguration.class,
    afterName = "pe.axiz.spring.outbox.AxizOutboxAutoConfiguration",
    beforeName = "pe.axiz.spring.audit.AxizAuditAutoConfiguration")
@ConditionalOnClass(name = "pe.axiz.spring.audit.IndependentAuditResources")
@ConditionalOnBean(OutboxWriter.class)
@EnableConfigurationProperties({AxizAuditProperties.class, AxizOutboxStoreProperties.class})
public class AxizOutboxJdbcAuditConfiguration {
  @Bean(destroyMethod = "close")
  @Lazy
  @ConditionalOnMissingBean
  IndependentAuditResources axizIndependentAuditResources(
      DataSource business,
      OutboxStore businessStore,
      AuditChainState businessState,
      @Qualifier("axizAuditDataSource") ObjectProvider<DataSource> dedicated,
      AxizOutboxStoreProperties properties,
      SchemaInitializer axizOutboxSchema,
      @Qualifier("axizOutboxPayloadProtector") PayloadProtector protection,
      OutboxWriteTracing tracing,
      ObjectProvider<Clock> clocks,
      ObjectProvider<MeterRegistry> registries,
      AxizAuditProperties audit) {
    if (!(businessStore instanceof JdbcOutboxStore && businessState instanceof JdbcAuditChainState))
      throw new IllegalStateException(
          "Custom audit persistence requires an explicit independent resource bundle");
    var pool =
        IndependentJdbcConnections.create(
                business, dedicated.getIfAvailable(), "audit", audit.pool())
            .observe(registries.getIfAvailable());
    try {
      var source = pool.connections();
      var transactions = new DataSourceTransactionManager(source);
      var connections = new SpringConnectionProvider(source);
      var dialect = SqlDialects.isH2(source) ? Dialect.H2 : Dialect.POSTGRESQL;
      var clock = clocks.getIfAvailable(Clock::systemUTC);
      var store =
          new JdbcOutboxStore(
              connections, new SpringTransactionRunner(transactions), properties.table(), dialect);
      var state =
          new JdbcAuditChainState(
              connections,
              source,
              properties.auditChainTable(),
              dialect,
              clock,
              properties.auditStatementTimeout());
      return new IndependentAuditResources(
          new OutboxWriter(store, clock, tracing, protection), state, transactions, pool);
    } catch (RuntimeException | Error failure) {
      try {
        pool.close();
      } catch (Exception closing) {
        failure.addSuppressed(closing);
      }
      throw failure;
    }
  }
}
