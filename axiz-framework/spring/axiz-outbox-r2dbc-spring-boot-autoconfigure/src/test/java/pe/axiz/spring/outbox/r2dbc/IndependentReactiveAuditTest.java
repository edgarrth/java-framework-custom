package pe.axiz.spring.outbox.r2dbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.spi.ConnectionFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.BeansException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import pe.axiz.core.audit.AuditIntegrity;
import pe.axiz.core.crypto.AsyncPayloadProtector;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.outbox.OutboxStore;
import pe.axiz.kit.r2dbc.R2dbcSql;
import pe.axiz.kit.r2dbc.ReactiveSql;
import pe.axiz.kit.reactor.audit.ReactiveAuditChainState;
import pe.axiz.kit.reactor.outbox.ReactiveOutboxWriter;
import pe.axiz.spring.audit.ReactiveIndependentAuditResources;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;
import pe.axiz.test.support.r2dbc.FakeR2dbc;
import reactor.core.publisher.Mono;

class IndependentReactiveAuditTest {
  private ApplicationContextRunner runner(ConnectionFactory source) {
    return new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizOutboxR2dbcAutoConfiguration.class, AxizOutboxR2dbcAuditConfiguration.class))
        .withPropertyValues("axiz.outbox.store=r2dbc", "axiz.audit.pool.max-size=1")
        .withBean(ConnectionFactory.class, () -> source)
        .withBean(ReactiveSql.class, () -> new R2dbcSql(source))
        .withBean(
            "axizOutboxAsyncPayloadProtector",
            AsyncPayloadProtector.class,
            () -> AsyncPayloadProtector.NONE);
  }

  @Test
  void reserveIsLazyCoherentBoundedAndClosedWithItsMetrics() {
    var source =
        new FakeR2dbc()
            .onQuery(
                "SELECT last_sequence,last_hash FROM tenant_chain WHERE chain_id=\\$1$",
                binds -> List.of())
            .onUpdate("INSERT INTO tenant_chain", binds -> 1L)
            .onQuery(
                "FROM tenant_chain .*FOR UPDATE",
                binds ->
                    List.of(
                        Map.of(
                            "last_sequence",
                            0L,
                            "last_hash",
                            AuditIntegrity.initial("independent").hash())))
            .onUpdate("UPDATE tenant_chain", binds -> 1L)
            .onQuery(
                "INSERT INTO tenant_outbox_aggregate", binds -> List.of(Map.of("last_seq", 1L)))
            .onUpdate("INSERT INTO tenant_outbox ", binds -> 1L);
    var metrics = new SimpleMeterRegistry();
    var reserved = new AtomicReference<ConnectionPool>();
    runner(source)
        .withBean(MeterRegistry.class, () -> metrics)
        .withPropertyValues(
            "axiz.outbox.table=tenant_outbox",
            "axiz.outbox.audit-chain-table=tenant_chain",
            "axiz.outbox.audit-statement-timeout=7s")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(AxizOutboxStoreProperties.class);
              assertThat(metrics.getMeters()).isEmpty();
              var resources = context.getBean(ReactiveIndependentAuditResources.class);
              var pool = (ConnectionPool) resources.writer().transactionResource();
              reserved.set(pool);
              assertThat(pool).isNotSameAs(source);
              assertThat(resources.state().transactionResource()).isSameAs(pool);
              assertThat(
                      ((R2dbcTransactionManager) resources.transactions()).getConnectionFactory())
                  .isSameAs(pool);
              assertThat(metrics.get("axiz.r2dbc.connections.max").gauge().value()).isEqualTo(1d);
              assertThat(
                      context
                          .getBean(ReactiveAuditChainState.class)
                          .checkpoint("business")
                          .block(Duration.ofSeconds(2)))
                  .isNotNull();
              assertThat(resources.state().checkpoint("independent").block(Duration.ofSeconds(2)))
                  .isNotNull();
              var event =
                  EventEnvelope.builder()
                      .id("custom-table")
                      .source("urn:axiz:test")
                      .type("test.created")
                      .time(Instant.EPOCH)
                      .dataContentType("application/json")
                      .data(new byte[] {'{', '}'})
                      .build();
              TransactionalOperator.create(resources.transactions())
                  .transactional(
                      resources
                          .state()
                          .advance(
                              "independent",
                              head ->
                                  new AuditIntegrity(
                                      head.chainId(),
                                      head.sequence() + 1,
                                      head.hash(),
                                      "a".repeat(64),
                                      null,
                                      null))
                          .then(resources.writer().write("audit", event, "operation")))
                  .block(Duration.ofSeconds(2));
              assertThat(source.last("INSERT INTO tenant_outbox ").sql()).contains("tenant_outbox");
              int connection = source.last("INSERT INTO tenant_outbox ").connection();
              assertThat(source.last("UPDATE tenant_chain").connection()).isEqualTo(connection);
              assertThat(source.events()).contains("commit:" + connection);
              assertThat(
                      source.executions().stream()
                          .filter(e -> e.sql().contains("FROM tenant_chain"))
                          .count())
                  .isEqualTo(3L);
            });
    assertThat(reserved.get().isDisposed()).isTrue();
    assertThat(metrics.getMeters()).isEmpty();
  }

  @Test
  void configuredAuditDeadlineAppliesToBusinessAndIndependentStates() {
    var stalled = mock(ConnectionFactory.class);
    Mockito.when(stalled.getMetadata()).thenReturn(() -> "PostgreSQL");
    Mockito.when(stalled.create()).thenReturn(Mono.never());
    runner(stalled)
        .withPropertyValues("axiz.outbox.audit-statement-timeout=50ms")
        .run(
            context -> {
              assertThat(context).hasNotFailed().hasSingleBean(AxizOutboxStoreProperties.class);
              var independent = context.getBean(ReactiveIndependentAuditResources.class);
              for (var state :
                  List.of(context.getBean(ReactiveAuditChainState.class), independent.state())) {
                var signal =
                    state.checkpoint("deadline").materialize().block(Duration.ofSeconds(1));
                assertThat(signal).isNotNull();
                assertThat(signal.getThrowable())
                    .isInstanceOf(TimeoutException.class)
                    .hasMessageContaining("50ms");
              }
            });
  }

  @Test
  void customPersistenceNeedsAnExplicitBundleForEachOverriddenResource() {
    var base = runner(new FakeR2dbc());
    for (var customized :
        List.of(
            base.withBean(OutboxStore.class, () -> mock(OutboxStore.class)),
            base.withBean(ReactiveAuditChainState.class, () -> mock(ReactiveAuditChainState.class)),
            base.withBean(ReactiveOutboxWriter.class, () -> mock(ReactiveOutboxWriter.class)))) {
      customized.run(
          context -> {
            assertThat(context).hasNotFailed();
            var error =
                assertThrows(
                    BeansException.class,
                    () -> context.getBean(ReactiveIndependentAuditResources.class));
            assertThat(error)
                .hasRootCauseMessage(
                    "La auditoría personalizada requiere un bean ReactiveIndependentAuditResources explícito");
          });
    }
  }
}
