package pe.axiz.spring.outbox.r2dbc;

import io.micrometer.core.instrument.MeterRegistry;
import io.r2dbc.spi.ConnectionFactory;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import pe.axiz.adapter.outbox.r2dbc.R2dbcAuditChainState;
import pe.axiz.adapter.outbox.r2dbc.R2dbcOutboxStore;
import pe.axiz.adapter.outbox.r2dbc.R2dbcOutboxWriter;
import pe.axiz.core.crypto.AsyncPayloadProtector;
import pe.axiz.core.outbox.OutboxStore;
import pe.axiz.kit.reactor.audit.ReactiveAuditChainState;
import pe.axiz.kit.reactor.outbox.ReactiveOutboxWriter;
import pe.axiz.spring.audit.AxizAuditProperties;
import pe.axiz.spring.audit.ReactiveIndependentAuditResources;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;
import pe.axiz.spring.r2dbc.DatabaseClientReactiveSql;
import pe.axiz.spring.r2dbc.IndependentR2dbcConnections;

/** Recursos de auditoría nativa independientes del pool de negocio. */
@AutoConfiguration(
    after = AxizOutboxR2dbcAutoConfiguration.class,
    beforeName = "pe.axiz.spring.audit.AxizAuditAutoConfiguration")
@ConditionalOnClass(name = "pe.axiz.spring.audit.ReactiveIndependentAuditResources")
@ConditionalOnBean(ReactiveOutboxWriter.class)
@EnableConfigurationProperties({
  AxizAuditProperties.class,
  AxizOutboxStoreProperties.class,
  AxizOutboxR2dbcProperties.class
})
public class AxizOutboxR2dbcAuditConfiguration {
  @Bean(destroyMethod = "close")
  @Lazy
  @ConditionalOnMissingBean
  ReactiveIndependentAuditResources axizReactiveIndependentAuditResources(
      ConnectionFactory source,
      OutboxStore businessStore,
      ReactiveAuditChainState businessState,
      ReactiveOutboxWriter businessWriter,
      @Qualifier("axizAuditConnectionFactory") ObjectProvider<ConnectionFactory> dedicated,
      AxizOutboxR2dbcProperties p,
      AxizOutboxStoreProperties store,
      @Qualifier("axizOutboxAsyncPayloadProtector") AsyncPayloadProtector protection,
      ObjectProvider<Clock> clocks,
      ObjectProvider<MeterRegistry> registries,
      AxizAuditProperties audit) {
    if (!(businessStore instanceof R2dbcOutboxStore
        && businessState instanceof R2dbcAuditChainState
        && businessWriter instanceof R2dbcOutboxWriter))
      throw new IllegalStateException(
          "La auditoría personalizada requiere un bean ReactiveIndependentAuditResources explícito");
    var pool =
        IndependentR2dbcConnections.create(
                source, dedicated.getIfAvailable(), "audit", audit.pool())
            .observe(registries.getIfAvailable());
    try {
      var connections = pool.connections();
      var sql = new DatabaseClientReactiveSql(DatabaseClient.create(connections));
      var clock = clocks.getIfAvailable(Clock::systemUTC);
      var writer =
          new R2dbcOutboxWriter(
              new R2dbcOutboxStore(sql, store.table(), p.statementTimeout()), clock, protection);
      var state =
          new R2dbcAuditChainState(
              sql, connections, store.auditChainTable(), clock, store.auditStatementTimeout());
      return new ReactiveIndependentAuditResources(
          writer, state, new R2dbcTransactionManager(connections), pool);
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
