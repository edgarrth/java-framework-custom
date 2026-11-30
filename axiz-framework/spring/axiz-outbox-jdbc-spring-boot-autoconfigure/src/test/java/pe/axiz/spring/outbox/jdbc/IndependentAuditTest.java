package pe.axiz.spring.outbox.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.core.audit.AuditEvent;
import pe.axiz.core.audit.AuditSealer;
import pe.axiz.core.audit.InMemoryAuditChainState;
import pe.axiz.core.commons.TransactionOutcome;
import pe.axiz.core.outbox.OutboxWriter;
import pe.axiz.spring.audit.AuditOutsideTransaction;
import pe.axiz.spring.audit.IndependentAuditResources;
import pe.axiz.spring.audit.TransactionalAuditPublisher;
import pe.axiz.spring.outbox.AxizOutboxAutoConfiguration;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;

class IndependentAuditTest {
  @Test
  void failuresCommitWhileBusinessOwnsEveryConnectionAndItsChainHead() throws Exception {
    var config = new HikariConfig();
    config.setJdbcUrl("jdbc:h2:mem:independent-audit;DB_CLOSE_DELAY=-1");
    config.setMaximumPoolSize(1);
    config.setMinimumIdle(0);
    config.setConnectionTimeout(300);
    try (var main = new HikariDataSource(config)) {
      var business = new DataSourceTransactionManager(main);
      new ApplicationContextRunner()
          .withConfiguration(
              AutoConfigurations.of(
                  AxizOutboxJdbcAutoConfiguration.class,
                  AxizOutboxAutoConfiguration.class,
                  AxizOutboxJdbcAuditConfiguration.class))
          .withBean(DataSource.class, () -> main, definition -> definition.setDestroyMethodName(""))
          .withBean(PlatformTransactionManager.class, () -> business)
          .withPropertyValues(
              "axiz.outbox.initialize-schema=ALWAYS",
              "axiz.outbox.table=tenant_outbox",
              "axiz.outbox.audit-chain-table=tenant_chain",
              "axiz.outbox.audit-statement-timeout=7s",
              "axiz.outbox.relay.enabled=false",
              "axiz.audit.pool.max-size=1",
              "axiz.audit.pool.acquire-timeout=300ms")
          .run(
              context -> {
                assertThat(context).hasNotFailed().hasSingleBean(AxizOutboxStoreProperties.class);
                var resources = context.getBean(IndependentAuditResources.class);
                assertThat(resources.writer().transactionResource()).isNotSameAs(main);
                assertThat(resources.state().transactionResource())
                    .isSameAs(resources.writer().transactionResource());
                assertThrows(
                    IllegalArgumentException.class,
                    () ->
                        new IndependentAuditResources(
                            resources.writer(), resources.state(), business, () -> {}));
                var fallback = new CopyOnWriteArrayList<AuditEvent>();
                var durable =
                    new AuditSealer(
                        "durable",
                        AuditSealer.Mode.HASH,
                        context.getBean(AuditChainState.class),
                        null,
                        null);
                var failure =
                    new AuditSealer(
                        "durable-failure", AuditSealer.Mode.HASH, resources.state(), null, null);
                try (var publisher =
                    TransactionalAuditPublisher.builder()
                        .outbox(context.getBean(OutboxWriter.class))
                        .destination("audit")
                        .fallback(fallback::add)
                        .outside(AuditOutsideTransaction.FAIL)
                        .transactions(business)
                        .timeout(Duration.ofSeconds(2))
                        .concurrency(1)
                        .durable(durable)
                        .degradation(
                            new AuditSealer(
                                "degradation",
                                AuditSealer.Mode.HASH,
                                new InMemoryAuditChainState(Clock.systemUTC(), 4),
                                null,
                                null))
                        .failures(resources, failure)
                        .build()) {
                  var tx = new TransactionTemplate(business);
                  tx.executeWithoutResult(
                      status -> {
                        durable.seal(
                            event(AuditEvent.Outcome.SUCCESS)); // hold the business chain head
                        assertThat(main.getHikariPoolMXBean().getActiveConnections()).isEqualTo(1);
                        publisher.publish(
                            event(AuditEvent.Outcome.FAILURE)); // no boundary buffer: direct route
                        assertThat(fallback).isEmpty();
                        status.setRollbackOnly();
                      });
                  var jdbc = new JdbcTemplate(main);
                  assertThat(jdbc.queryForObject("SELECT count(*) FROM tenant_outbox", Long.class))
                      .isEqualTo(1L);
                  tx.executeWithoutResult(
                      status -> {
                        publisher.publish(event(AuditEvent.Outcome.SUCCESS));
                        status.setRollbackOnly();
                      });
                  assertThat(jdbc.queryForObject("SELECT count(*) FROM tenant_outbox", Long.class))
                      .isEqualTo(1L);
                  tx.executeWithoutResult(
                      status -> publisher.publish(event(AuditEvent.Outcome.SUCCESS)));
                  assertThat(jdbc.queryForObject("SELECT count(*) FROM tenant_outbox", Long.class))
                      .isEqualTo(2L);
                  assertThat(jdbc.queryForObject("SELECT count(*) FROM tenant_chain", Long.class))
                      .isEqualTo(2L);
                  assertThat(fallback).isEmpty();
                }
              });
      assertThat(main.isClosed()).isFalse();
    }
  }

  private static AuditEvent event(AuditEvent.Outcome outcome) {
    return AuditEvent.builder()
        .id("audit-fixture-" + outcome)
        .occurredAt(Instant.EPOCH)
        .service("test")
        .action("payment")
        .resourceType("order")
        .outcome(outcome)
        .actor(new AuditEvent.Actor("customer", "client", null))
        .transactionOutcome(TransactionOutcome.UNKNOWN)
        .operationOutcome(TransactionOutcome.UNKNOWN)
        .build();
  }
}
