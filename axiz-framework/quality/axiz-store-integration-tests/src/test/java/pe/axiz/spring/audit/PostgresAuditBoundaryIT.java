package pe.axiz.spring.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.pool.ConnectionPoolConfiguration;
import io.r2dbc.spi.ConnectionFactories;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.ConnectionFactoryOptions;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.GenericReactiveTransaction;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pe.axiz.adapter.outbox.jdbc.JdbcOutboxStore;
import pe.axiz.adapter.outbox.r2dbc.R2dbcAuditChainState;
import pe.axiz.adapter.outbox.r2dbc.R2dbcOutboxStore;
import pe.axiz.adapter.outbox.r2dbc.R2dbcOutboxWriter;
import pe.axiz.core.audit.AsyncAuditEventPublisher;
import pe.axiz.core.audit.AsyncStrictAuditPublisher;
import pe.axiz.core.audit.AttemptOutcome;
import pe.axiz.core.audit.AuditChainVerifier;
import pe.axiz.core.audit.AuditEvent;
import pe.axiz.core.audit.AuditEventJson;
import pe.axiz.core.audit.AuditIntegrity;
import pe.axiz.core.audit.Auditable;
import pe.axiz.core.audit.QueuedAsyncAuditPublisher;
import pe.axiz.core.commons.TransactionOutcome;
import pe.axiz.core.crypto.AsyncPayloadProtector;
import pe.axiz.core.json.JsonReader;
import pe.axiz.core.messaging.CloudEventJson;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.kit.r2dbc.ReactiveSql;
import pe.axiz.kit.reactor.audit.ReactiveAuditChainState;
import pe.axiz.kit.reactor.outbox.ReactiveOutboxWriter;
import pe.axiz.quality.containers.TestContainerImages;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import pe.axiz.spring.foundation.ReactiveDispatchBoundary;
import pe.axiz.spring.foundation.ReactiveInfrastructureBootstrap;
import pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties;
import pe.axiz.spring.outbox.r2dbc.AxizOutboxR2dbcAuditConfiguration;
import pe.axiz.spring.outbox.r2dbc.AxizOutboxR2dbcAutoConfiguration;
import pe.axiz.spring.r2dbc.DatabaseClientReactiveSql;
import pe.axiz.spring.r2dbc.IndependentR2dbcConnections;
import pe.axiz.spring.test.BlockHoundExtension;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

/** Transacciones R2DBC reales, callbacks nativos y una única conexión PostgreSQL de pool. */
@ExtendWith(BlockHoundExtension.class)
@Timeout(60)
class PostgresAuditBoundaryIT {
  private static PostgreSQLContainer postgres;
  private static PGSimpleDataSource source;
  private ConnectionPool pool;
  private DatabaseClient client;

  @Test
  void autoConfiguredAuditReservationCommitsAndRollsBackAtomicallyWithOneConnection() {
    autoConfiguredRunner()
        .run(
            context -> {
              assertNull(context.getStartupFailure());
              assertEquals(1, context.getBeansOfType(AxizOutboxStoreProperties.class).size());
              var resources = context.getBean(ReactiveIndependentAuditResources.class);
              var independent = TransactionalOperator.create(resources.transactions());
              var business = TransactionalOperator.create(new R2dbcTransactionManager(pool));
              var committed =
                  resources
                      .state()
                      .advance(
                          "configured",
                          head ->
                              new AuditIntegrity(
                                  head.chainId(),
                                  head.sequence() + 1,
                                  head.hash(),
                                  "a".repeat(64),
                                  null,
                                  null))
                      .then(
                          resources
                              .writer()
                              .write("audit", configuredEvent("committed"), "operation"));
              business
                  .transactional(
                      client
                          .sql("SELECT 1")
                          .fetch()
                          .one()
                          .then(independent.transactional(committed)))
                  .block(Duration.ofSeconds(5));
              assertEquals(
                  1L,
                  client
                      .sql("SELECT COUNT(*) FROM axiz_outbox")
                      .map(row -> row.get(0, Long.class))
                      .one()
                      .block(Duration.ofSeconds(2)));
              assertEquals(
                  1,
                  resources
                      .state()
                      .checkpoint("configured")
                      .block(Duration.ofSeconds(2))
                      .sequence());
              var rolledBack =
                  resources
                      .state()
                      .advance(
                          "configured",
                          head ->
                              new AuditIntegrity(
                                  head.chainId(),
                                  head.sequence() + 1,
                                  head.hash(),
                                  "b".repeat(64),
                                  null,
                                  null))
                      .then(
                          resources
                              .writer()
                              .write("audit", configuredEvent("rolled-back"), "operation"))
                      .then(Mono.error(new IllegalStateException("rollback both audit resources")));
              StepVerifier.create(independent.transactional(rolledBack))
                  .expectErrorMessage("rollback both audit resources")
                  .verify(Duration.ofSeconds(5));
              assertEquals(
                  1L,
                  client
                      .sql("SELECT COUNT(*) FROM axiz_outbox")
                      .map(row -> row.get(0, Long.class))
                      .one()
                      .block(Duration.ofSeconds(2)));
              assertEquals(
                  1,
                  resources
                      .state()
                      .checkpoint("configured")
                      .block(Duration.ofSeconds(2))
                      .sequence());
            });
  }

  private ReactiveWebApplicationContextRunner autoConfiguredRunner() {
    return new ReactiveWebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizOutboxR2dbcAutoConfiguration.class, AxizOutboxR2dbcAuditConfiguration.class))
        .withBean(
            ConnectionFactory.class, () -> pool, definition -> definition.setDestroyMethodName(""))
        .withBean(ReactiveSql.class, () -> new DatabaseClientReactiveSql(client))
        .withBean(
            "axizOutboxAsyncPayloadProtector",
            AsyncPayloadProtector.class,
            () -> AsyncPayloadProtector.NONE)
        .withPropertyValues(
            "axiz.outbox.store=r2dbc",
            "axiz.audit.pool.max-size=1",
            "axiz.audit.pool.acquire-timeout=500ms");
  }

  @Test
  void autoConfiguredStrictPublisherCommitsWhileBusinessRollsBackItsOnlyConnection() {
    autoConfiguredRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizAuditAutoConfiguration.class,
                AxizNativeAuditAutoConfiguration.class,
                AxizStrictAuditAutoConfiguration.class))
        .withBean(DatabaseClient.class, () -> client)
        .withBean(ReactiveTransactionManager.class, () -> new R2dbcTransactionManager(pool))
        .withPropertyValues(
            "axiz.config.environment=test",
            "axiz.audit.mode=DURABLE",
            "axiz.audit.strict.enabled=true",
            "axiz.audit.strict.mode=DURABLE",
            "axiz.outbox.relay.enabled=false",
            "axiz.audit.durable.outside-transaction=fail")
        .run(
            context -> {
              assertNull(context.getStartupFailure());
              var strict = context.getBean(AsyncStrictAuditPublisher.class);
              var business =
                  TransactionalOperator.create(context.getBean(ReactiveTransactionManager.class));
              Mono<Void> work =
                  client
                      .sql("SELECT 1")
                      .fetch()
                      .one()
                      .then(
                          Mono.defer(
                              () -> {
                                assertEquals(1, pool.getMetrics().orElseThrow().acquiredSize());
                                return Mono.fromCompletionStage(
                                    () -> strict.publish(strictEvent()));
                              }))
                      .then(Mono.error(new IllegalStateException("rollback de negocio")));
              StepVerifier.create(business.transactional(work).subscribeOn(Schedulers.parallel()))
                  .expectErrorMessage("rollback de negocio")
                  .verify(Duration.ofSeconds(10));
              assertEquals(
                  1L,
                  client
                      .sql("SELECT COUNT(*) FROM axiz_outbox")
                      .map(row -> row.get(0, Long.class))
                      .one()
                      .block(Duration.ofSeconds(2)));
              assertEquals(
                  1L,
                  client
                      .sql("SELECT COUNT(*) FROM axiz_audit_chain")
                      .map(row -> row.get(0, Long.class))
                      .one()
                      .block(Duration.ofSeconds(2)));
            });
  }

  private static EventEnvelope configuredEvent(String id) {
    return EventEnvelope.builder()
        .id(id)
        .source("urn:axiz:test")
        .type("test.audit")
        .time(Instant.EPOCH)
        .dataContentType("application/json")
        .data(new byte[] {'{', '}'})
        .build();
  }

  @BeforeAll
  static void start() {
    boolean docker = DockerClientFactory.instance().isDockerAvailable();
    if (Boolean.getBoolean("axiz.it.requireDocker"))
      Assertions.assertTrue(docker, "Docker is required");
    Assumptions.assumeTrue(docker, "Docker unavailable");
    postgres = TestContainerImages.postgres();
    postgres.start();
    source = new PGSimpleDataSource();
    source.setURL(postgres.getJdbcUrl());
    source.setUser(postgres.getUsername());
    source.setPassword(postgres.getPassword());
    ReactiveInfrastructureBootstrap.initialize();
  }

  @AfterAll
  static void stop() {
    if (postgres != null) postgres.stop();
  }

  @BeforeEach
  void schema() throws Exception {
    try (var connection = source.getConnection();
        var statement = connection.createStatement();
        var script = JdbcOutboxStore.class.getResourceAsStream("/axiz/sql/outbox-postgresql.sql")) {
      statement.execute("DROP TABLE IF EXISTS axiz_outbox");
      statement.execute("DROP TABLE IF EXISTS axiz_audit_chain");
      statement.execute("DROP TABLE IF EXISTS axiz_outbox_aggregate");
      statement.execute("DROP TABLE IF EXISTS audit_effects");
      assertNotNull(script);
      for (String sql :
          new String(script.readAllBytes(), StandardCharsets.UTF_8)
              .replaceAll("(?m)--.*", "")
              .split(";")) if (!sql.isBlank()) statement.execute(sql);
      statement.execute("CREATE TABLE audit_effects(id VARCHAR(100) PRIMARY KEY)");
    }
    var factory =
        ConnectionFactories.get(
            ConnectionFactoryOptions.builder()
                .option(ConnectionFactoryOptions.DRIVER, "postgresql")
                .option(ConnectionFactoryOptions.HOST, postgres.getHost())
                .option(ConnectionFactoryOptions.PORT, postgres.getMappedPort(5432))
                .option(ConnectionFactoryOptions.DATABASE, postgres.getDatabaseName())
                .option(ConnectionFactoryOptions.USER, postgres.getUsername())
                .option(ConnectionFactoryOptions.PASSWORD, postgres.getPassword())
                .build());
    pool =
        new ConnectionPool(
            ConnectionPoolConfiguration.builder(factory)
                .maxSize(1)
                .initialSize(0)
                .maxAcquireTime(Duration.ofSeconds(2))
                .build());
    client = DatabaseClient.create(pool);
  }

  @AfterEach
  void close() {
    pool.dispose();
  }

  @Configuration(proxyBeanMethods = false)
  @EnableTransactionManagement
  static class Config {
    @Bean
    Business business(DatabaseClient client) {
      return new Business(client);
    }
  }

  static class Business {
    private final DatabaseClient client;

    Business(DatabaseClient client) {
      this.client = client;
    }

    @Auditable(action = "success", resource = "test")
    @Transactional
    public Mono<String> success() {
      return client
          .sql("INSERT INTO audit_effects VALUES ('success')")
          .fetch()
          .rowsUpdated()
          .thenReturn("ok");
    }

    @Auditable(action = "failure", resource = "test")
    @Transactional
    public Mono<Void> failure() {
      return client
          .sql("INSERT INTO audit_effects VALUES ('failure')")
          .fetch()
          .rowsUpdated()
          .then(Mono.error(new IllegalStateException("original business failure")));
    }

    @Auditable(action = "no-transaction", resource = "test")
    public Mono<Void> noTransaction() {
      return Mono.error(new IllegalStateException("original without transaction"));
    }
  }

  private ReactiveWebApplicationContextRunner runner() {
    return runner(R2dbcTransactionManager::new);
  }

  private ReactiveWebApplicationContextRunner runner(
      Function<ConnectionFactory, ReactiveTransactionManager> transactions) {
    return runner(transactions, () -> independentResources(transactions));
  }

  private ReactiveWebApplicationContextRunner runner(
      Function<ConnectionFactory, ReactiveTransactionManager> transactions,
      Supplier<ReactiveIndependentAuditResources> independent) {
    var store =
        new R2dbcOutboxStore(
            new DatabaseClientReactiveSql(client), "axiz_outbox", Duration.ofSeconds(5));
    return new ReactiveWebApplicationContextRunner()
        .withPropertyValues("axiz.config.environment=test")
        .withConfiguration(
            AutoConfigurations.of(
                AxizAuditAutoConfiguration.class,
                AxizNativeAuditAutoConfiguration.class,
                AxizStrictAuditAutoConfiguration.class))
        .withUserConfiguration(Config.class)
        .withPropertyValues(
            "axiz.audit.mode=DURABLE",
            "axiz.outbox.relay.enabled=false",
            "axiz.audit.durable.outside-transaction=fail")
        .withBean(DatabaseClient.class, () -> client)
        .withBean(
            ReactiveAuditChainState.class,
            () ->
                new R2dbcAuditChainState(
                    new DatabaseClientReactiveSql(client),
                    pool,
                    "axiz_audit_chain",
                    Clock.systemUTC(),
                    Duration.ofSeconds(2)))
        .withBean(ReactiveTransactionManager.class, () -> transactions.apply(pool))
        .withBean(ReactiveIndependentAuditResources.class, independent)
        .withBean(
            ReactiveOutboxWriter.class, () -> new R2dbcOutboxWriter(store, Clock.systemUTC()));
  }

  private int count(String table) throws Exception {
    try (var connection = source.getConnection();
        var statement = connection.createStatement();
        var rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
      assertTrue(rows.next());
      return rows.getInt(1);
    }
  }

  private Map<String, @Nullable Object> audit() throws Exception {
    try (var connection = source.getConnection();
        var statement = connection.createStatement();
        var rows = statement.executeQuery("SELECT envelope FROM axiz_outbox")) {
      assertTrue(rows.next());
      var envelope = CloudEventJson.read(rows.getString(1));
      return JsonReader.parseObject(new String(envelope.data(), StandardCharsets.UTF_8));
    }
  }

  @Test
  void successAndEvidenceShareTheCommitWithoutBlocking() {
    runner()
        .run(
            ctx -> {
              assertNull(ctx.getStartupFailure());
              StepVerifier.create(
                      Mono.defer(() -> ctx.getBean(Business.class).success())
                          .subscribeOn(Schedulers.parallel()))
                  .expectNext("ok")
                  .verifyComplete();
              assertEquals(1, count("audit_effects"));
              assertEquals(1, count("axiz_outbox"));
              assertEquals("COMMITTED", audit().get("transactionOutcome"));
            });
  }

  @Test
  void failureIsPersistedAfterRollbackAndConnectionRelease() {
    runner()
        .run(
            ctx -> {
              StepVerifier.create(
                      Mono.defer(() -> ctx.getBean(Business.class).failure())
                          .subscribeOn(Schedulers.parallel()))
                  .expectErrorMatches(
                      e ->
                          e instanceof IllegalStateException
                              && e.getMessage().equals("original business failure"))
                  .verify();
              assertEquals(0, count("audit_effects"));
              assertEquals(1, count("axiz_outbox"));
              assertEquals("ROLLED_BACK", audit().get("transactionOutcome"));
              assertEquals("UNKNOWN", audit().get("operationOutcome"));
              assertEquals(
                  0,
                  ((ReactiveTransactionalAuditPublisher) ctx.getBean(ReactiveAuditPublisher.class))
                      .notConfirmedCount());
            });
  }

  @Test
  void outerTransactionDefersFailureUntilTheMessageBoundaryExits() {
    runner()
        .run(
            ctx -> {
              var transaction =
                  TransactionalOperator.create(ctx.getBean(ReactiveTransactionManager.class));
              var business = ctx.getBean(Business.class);
              var boundary = ctx.getBean(ReactiveDispatchBoundary.class);
              Mono<Void> work =
                  business
                      .failure()
                      .onErrorResume(
                          original ->
                              client
                                  .sql("SELECT COUNT(*) FROM axiz_outbox")
                                  .map(row -> row.get(0, Long.class))
                                  .one()
                                  .doOnNext(n -> assertEquals(0L, n))
                                  .then(Mono.error(original)));
              StepVerifier.create(
                      boundary
                          .wrap(transaction.transactional(work))
                          .subscribeOn(Schedulers.parallel()))
                  .expectErrorMatches(e -> e.getMessage().equals("original business failure"))
                  .verify();
              assertEquals(0, count("audit_effects"));
              assertEquals(1, count("axiz_outbox"));
              assertEquals("ROLLED_BACK", audit().get("transactionOutcome"));
              assertEquals(
                  0,
                  ((ReactiveTransactionalAuditPublisher) ctx.getBean(ReactiveAuditPublisher.class))
                      .notConfirmedCount());
            });
  }

  @Test
  void failureWithoutBusinessTransactionStillHasIndependentDurableEvidence() {
    runner()
        .run(
            ctx -> {
              StepVerifier.create(
                      Mono.defer(() -> ctx.getBean(Business.class).noTransaction())
                          .subscribeOn(Schedulers.parallel()))
                  .expectErrorMessage("original without transaction")
                  .verify();
              assertEquals(1, count("axiz_outbox"));
              assertEquals("UNKNOWN", audit().get("transactionOutcome"));
            });
  }

  @Test
  void durableWriteErrorFallsBackWithoutReplacingTheOriginalBusinessError() throws Exception {
    try (var connection = source.getConnection();
        var statement = connection.createStatement()) {
      statement.execute(
          "ALTER TABLE axiz_outbox ADD CONSTRAINT reject_audit CHECK (false) NOT VALID");
    }
    var delivered = new CompletableFuture<AuditEvent>();
    runner()
        .withBean(
            AsyncAuditSink.class,
            () ->
                new AsyncAuditSink(
                    "test",
                    event -> {
                      delivered.complete(event);
                      return CompletableFuture.completedFuture(null);
                    }))
        .run(
            ctx -> {
              StepVerifier.create(
                      Mono.defer(() -> ctx.getBean(Business.class).failure())
                          .subscribeOn(Schedulers.parallel()))
                  .expectErrorMessage("original business failure")
                  .verify();
              var fallback = delivered.get(5, TimeUnit.SECONDS);
              assertEquals("NOT_CONFIRMED", fallback.persistence());
              assertEquals("ROLLED_BACK", fallback.transactionOutcome().name());
              assertEquals(
                  1,
                  ((ReactiveTransactionalAuditPublisher) ctx.getBean(ReactiveAuditPublisher.class))
                      .notConfirmedCount());
              assertEquals(0, count("audit_effects"));
              assertEquals(0, count("axiz_outbox"));
              var queue = (QueuedAsyncAuditPublisher) ctx.getBean(AsyncAuditEventPublisher.class);
              assertEquals(0, queue.lostCount());
              var registry = new SimpleMeterRegistry();
              ctx.getBeansOfType(MeterBinder.class)
                  .values()
                  .forEach(binder -> binder.bindTo(registry));
              assertEquals(
                  1.0,
                  registry.get("axiz.audit.persistence.not.confirmed").functionCounter().count());
            });
  }

  @Test
  void lostCommitAcknowledgementAndTimeoutKeepBothNativeAttempts() {
    for (boolean timeout : List.of(false, true)) {
      var delivered = new CompletableFuture<AuditEvent>();
      Function<ConnectionFactory, ReactiveTransactionManager> transactions =
          factory ->
              new R2dbcTransactionManager(factory) {
                @Override
                protected Mono<Void> doCommit(
                    TransactionSynchronizationManager manager, GenericReactiveTransaction status) {
                  Mono<Void> acknowledgement =
                      timeout
                          ? Mono.delay(Duration.ofSeconds(1)).then()
                          : Mono.error(
                              new TransactionSystemException("commit acknowledgement lost"));
                  return super.doCommit(manager, status).then(acknowledgement);
                }
              };
      runner(transactions)
          .withPropertyValues("axiz.audit.durable.failure-timeout=150ms")
          .withBean(
              AsyncAuditSink.class,
              () ->
                  new AsyncAuditSink(
                      "capture",
                      event -> {
                        delivered.complete(event);
                        return CompletableFuture.completedFuture(null);
                      }))
          .run(
              ctx -> {
                StepVerifier.create(
                        Mono.defer(() -> ctx.getBean(Business.class).noTransaction())
                            .subscribeOn(Schedulers.parallel()))
                    .expectErrorMessage("original without transaction")
                    .verify(Duration.ofSeconds(3));
                AuditEvent fallback = delivered.get(3, TimeUnit.SECONDS);
                assertEquals("UNCERTAIN", fallback.persistence());
                assertEquals(
                    AttemptOutcome.UNKNOWN, fallback.integrity().previousAttempt().outcome());
                assertEquals(
                    AuditChainVerifier.IntegrityStatus.INTACT,
                    AuditChainVerifier.verify(List.of(fallback), null, null).integrity());
                try (var connection = source.getConnection()) {
                  var ref = fallback.integrity().previousAttempt();
                  // Se identifica el intento real decodificando; el id del hecho no es, de forma
                  // deliberada, el id del outbox.
                  try (var all = connection.createStatement();
                      var rows = all.executeQuery("SELECT envelope FROM axiz_outbox")) {
                    boolean found = false;
                    while (rows.next()) {
                      var primary =
                          AuditEventJson.read(
                              new String(
                                  CloudEventJson.read(rows.getString(1)).data(),
                                  StandardCharsets.UTF_8));
                      if (primary.integrity().hash().equals(ref.hash())
                          && primary.id().equals(fallback.id())) {
                        found = true;
                        assertEquals(
                            AuditChainVerifier.IntegrityStatus.INTACT,
                            AuditChainVerifier.verify(List.of(primary), null, null).integrity());
                      }
                    }
                    assertTrue(found, "actual commit survives the lost acknowledgement or timeout");
                  }
                }
              });
    }
  }

  @Test
  void nativeStrictOutboxConfirmsCommitAndFailsClosedOnAnUnwritableStore() throws Exception {
    runner()
        .withPropertyValues(
            "axiz.audit.mode=ASYNC",
            "axiz.audit.strict.enabled=true",
            "axiz.audit.strict.mode=DURABLE")
        .run(
            ctx -> {
              assertNull(ctx.getStartupFailure());
              var strict = ctx.getBean(AsyncStrictAuditPublisher.class);
              StepVerifier.create(
                      Mono.fromCompletionStage(() -> strict.publish(strictEvent()))
                          .subscribeOn(Schedulers.parallel()))
                  .expectComplete()
                  .verify(Duration.ofSeconds(5));
              assertEquals(1, count("axiz_outbox"));
              try (var connection = source.getConnection();
                  var statement = connection.createStatement()) {
                statement.execute(
                    "ALTER TABLE axiz_outbox ADD CONSTRAINT reject_strict CHECK (false) NOT VALID");
              }
              StepVerifier.create(
                      Mono.fromCompletionStage(() -> strict.publish(strictEvent()))
                          .subscribeOn(Schedulers.parallel()))
                  .expectError()
                  .verify(Duration.ofSeconds(5));
              assertEquals(1, count("axiz_outbox"));
            });
  }

  @Test
  void nativeStrictLostAcknowledgementDoesNotReturnSuccessOrEraseTheCommittedRecord() {
    Function<ConnectionFactory, ReactiveTransactionManager> transactions =
        factory ->
            new R2dbcTransactionManager(factory) {
              @Override
              protected Mono<Void> doCommit(
                  TransactionSynchronizationManager manager, GenericReactiveTransaction status) {
                return super.doCommit(manager, status)
                    .then(Mono.error(new TransactionSystemException("ack lost")));
              }
            };
    runner(transactions)
        .withPropertyValues(
            "axiz.audit.mode=ASYNC",
            "axiz.audit.strict.enabled=true",
            "axiz.audit.strict.mode=DURABLE")
        .run(
            ctx -> {
              assertNull(ctx.getStartupFailure());
              StepVerifier.create(
                      Mono.fromCompletionStage(
                              () ->
                                  ctx.getBean(AsyncStrictAuditPublisher.class)
                                      .publish(strictEvent()))
                          .subscribeOn(Schedulers.parallel()))
                  .expectError()
                  .verify(Duration.ofSeconds(5));
              assertEquals(1, count("axiz_outbox"));
            });
  }

  private ReactiveIndependentAuditResources independentResources() {
    return independentResources(R2dbcTransactionManager::new);
  }

  private ReactiveIndependentAuditResources independentResources(
      Function<ConnectionFactory, ReactiveTransactionManager> transactions) {
    var resources =
        IndependentR2dbcConnections.create(
            pool, null, "audit", new IndependentPoolPolicy(1, Duration.ofSeconds(1)));
    var sql = new DatabaseClientReactiveSql(DatabaseClient.create(resources.connections()));
    return new ReactiveIndependentAuditResources(
        new R2dbcOutboxWriter(
            new R2dbcOutboxStore(sql, "axiz_outbox", Duration.ofSeconds(2)), Clock.systemUTC()),
        new R2dbcAuditChainState(
            sql,
            resources.connections(),
            "axiz_audit_chain",
            Clock.systemUTC(),
            Duration.ofSeconds(1)),
        transactions.apply(resources.connections()),
        resources);
  }

  @Test
  void independentStrictAndFailureRoutesProgressWhileBusinessHoldsItsOnlyConnectionAndHead()
      throws Exception {
    try (var independent = independentResources()) {
      runner(R2dbcTransactionManager::new, () -> independent)
          .withPropertyValues("axiz.audit.strict.enabled=true", "axiz.audit.strict.mode=DURABLE")
          .run(
              ctx -> {
                assertNull(ctx.getStartupFailure());
                var integrity = ctx.getBean(AuditIntegritySupport.class);
                var state = ctx.getBean(ReactiveAuditChainState.class);
                var publisher = ctx.getBean(ReactiveAuditPublisher.class);
                var strict = ctx.getBean(AsyncStrictAuditPublisher.class);
                var tx = TransactionalOperator.create(new R2dbcTransactionManager(pool));
                var failure =
                    AuditEvent.builder()
                        .id("independent-failure")
                        .occurredAt(Instant.EPOCH)
                        .service("vault")
                        .action("lookup")
                        .resourceType("token")
                        .actor(AuditEvent.Actor.system())
                        .outcome(AuditEvent.Outcome.FAILURE)
                        .transactionOutcome(TransactionOutcome.UNKNOWN)
                        .operationOutcome(TransactionOutcome.UNKNOWN)
                        .build();
                Mono<Void> work =
                    state
                        .advance(
                            integrity.chain("durable"),
                            head -> integrity.calculator().next(strictEvent(), head, null))
                        .then(
                            Mono.defer(
                                () -> {
                                  assertEquals(1, pool.getMetrics().orElseThrow().acquiredSize());
                                  return publisher.publish(failure);
                                }))
                        .then(Mono.fromCompletionStage(() -> strict.publish(strictEvent())))
                        .then(Mono.error(new IllegalStateException("business rollback")));
                StepVerifier.create(tx.transactional(work).subscribeOn(Schedulers.parallel()))
                    .expectErrorMessage("business rollback")
                    .verify(Duration.ofSeconds(10));
                assertEquals(2, count("axiz_outbox"));
                assertEquals(
                    0, ((ReactiveTransactionalAuditPublisher) publisher).notConfirmedCount());
                assertEquals(2, count("axiz_audit_chain"));
                try (var c = source.getConnection();
                    var st = c.createStatement();
                    var rows = st.executeQuery("SELECT chain_id FROM axiz_audit_chain")) {
                  while (rows.next()) {
                    String chain = rows.getString(1);
                    assertTrue(
                        chain.contains("/durable-failure/") || chain.contains("/strict-durable/"));
                  }
                }
              });
    }
  }

  @Test
  void independentHeadRollsBackWhenOutboxRejectsItsRecord() throws Exception {
    try (var independent = independentResources()) {
      runner(R2dbcTransactionManager::new, () -> independent)
          .withPropertyValues(
              "axiz.audit.mode=ASYNC",
              "axiz.audit.strict.enabled=true",
              "axiz.audit.strict.mode=DURABLE")
          .run(
              ctx -> {
                assertNull(ctx.getStartupFailure());
                try (var c = source.getConnection();
                    var st = c.createStatement()) {
                  st.execute(
                      "ALTER TABLE axiz_outbox ADD CONSTRAINT reject_independent CHECK (false) NOT VALID");
                }
                var strict = ctx.getBean(AsyncStrictAuditPublisher.class);
                StepVerifier.create(Mono.fromCompletionStage(() -> strict.publish(strictEvent())))
                    .expectError()
                    .verify(Duration.ofSeconds(5));
                assertEquals(0, count("axiz_audit_chain"));
                assertEquals(0, count("axiz_outbox"));
                try (var c = source.getConnection();
                    var st = c.createStatement()) {
                  st.execute("ALTER TABLE axiz_outbox DROP CONSTRAINT reject_independent");
                }
                StepVerifier.create(Mono.fromCompletionStage(() -> strict.publish(strictEvent())))
                    .verifyComplete();
                assertEquals(1, count("axiz_audit_chain"));
                assertEquals(1, count("axiz_outbox"));
              });
    }
  }

  private static AuditEvent strictEvent() {
    return AuditEvent.builder()
        .id("strict-ack")
        .occurredAt(Instant.EPOCH)
        .service("vault")
        .action("lookup")
        .resourceType("token")
        .resourceId(null)
        .actor(AuditEvent.Actor.system())
        .outcome(AuditEvent.Outcome.SUCCESS)
        .errorCode(null)
        .correlationId(null)
        .channel(null)
        .tenant(null)
        .details(Map.of())
        .transactionOutcome(TransactionOutcome.UNKNOWN)
        .operationOutcome(TransactionOutcome.UNKNOWN)
        .persistence(null)
        .integrity(null)
        .detailsSanitized(0)
        .build();
  }

  @Test
  void saturatedNativePoolHonorsTheAuditDeadlineAndPreservesTheBusinessError() {
    var delivered = new CompletableFuture<AuditEvent>();
    runner()
        .withPropertyValues("axiz.audit.durable.failure-timeout=30ms")
        .withBean(
            AsyncAuditSink.class,
            () ->
                new AsyncAuditSink(
                    "test",
                    event -> {
                      delivered.complete(event);
                      return CompletableFuture.completedFuture(null);
                    }))
        .run(
            ctx -> {
              var reserve =
                  (ConnectionFactory)
                      ctx.getBean(ReactiveIndependentAuditResources.class)
                          .writer()
                          .transactionResource();
              var held = Mono.from(reserve.create()).block(Duration.ofSeconds(5));
              assertNotNull(held);
              try {
                StepVerifier.create(
                        Mono.defer(() -> ctx.getBean(Business.class).noTransaction())
                            .subscribeOn(Schedulers.parallel()))
                    .expectErrorMessage("original without transaction")
                    .verify(Duration.ofSeconds(2));
                assertEquals("NOT_CONFIRMED", delivered.get(5, TimeUnit.SECONDS).persistence());
                assertEquals(
                    1,
                    ((ReactiveTransactionalAuditPublisher)
                            ctx.getBean(ReactiveAuditPublisher.class))
                        .notConfirmedCount());
              } finally {
                Mono.from(held.close()).block(Duration.ofSeconds(5));
              }
              assertEquals(0, count("axiz_outbox"));
            });
  }
}
