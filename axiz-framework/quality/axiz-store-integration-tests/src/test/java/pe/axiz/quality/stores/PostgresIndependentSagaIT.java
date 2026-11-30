package pe.axiz.quality.stores;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.axiz.core.saga.SagaState;
import pe.axiz.core.saga.SagaStateStore;
import pe.axiz.core.saga.SagaStatus;
import pe.axiz.quality.containers.TestContainerImages;
import pe.axiz.spring.saga.jdbc.AxizSagaJdbcAutoConfiguration;

@Timeout(90)
class PostgresIndependentSagaIT {
  @Test
  void saturationRollbackAndRowLockTimeoutDoNotConsumeTheBusinessPool() throws Exception {
    Docker.require();
    try (var postgres = TestContainerImages.postgres()) {
      postgres.start();
      var settings = new HikariConfig();
      settings.setJdbcUrl(postgres.getJdbcUrl());
      settings.setUsername(postgres.getUsername());
      settings.setPassword(postgres.getPassword());
      settings.setMaximumPoolSize(2);
      settings.setMinimumIdle(0);
      settings.setConnectionTimeout(1000);
      try (var main = new HikariDataSource(settings)) {
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AxizSagaJdbcAutoConfiguration.class))
            .withBean(
                DataSource.class, () -> main, definition -> definition.setDestroyMethodName(""))
            .withPropertyValues(
                "axiz.saga.initialize-schema=ALWAYS",
                "axiz.saga.pool.max-size=1",
                "axiz.saga.pool.acquire-timeout=2s",
                "axiz.saga.statement-timeout=1s")
            .run(
                ctx -> {
                  assertThat(ctx).hasNotFailed();
                  var store = ctx.getBean(SagaStateStore.class);
                  var tx = new TransactionTemplate(new DataSourceTransactionManager(main));
                  try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    for (int wave = 0; wave < 5; wave++) {
                      var barrier = new CyclicBarrier(2);
                      var futures = new ArrayList<Future<?>>();
                      for (int i = 0; i < 2; i++) {
                        String id = "parallel-" + wave + "-" + i;
                        futures.add(
                            executor.submit(
                                () ->
                                    tx.executeWithoutResult(
                                        status -> {
                                          try {
                                            barrier.await(5, TimeUnit.SECONDS);
                                          } catch (Exception failure) {
                                            throw new IllegalStateException(failure);
                                          }
                                          store.create(state(id));
                                          assertThat(store.find(id)).isPresent();
                                          status.setRollbackOnly();
                                        })));
                      }
                      for (var future : futures) future.get(10, TimeUnit.SECONDS);
                    }
                  }
                  var jdbc = new JdbcTemplate(main);
                  assertThat(jdbc.queryForObject("SELECT count(*) FROM axiz_saga", Long.class))
                      .isEqualTo(10L);
                  tx.executeWithoutResult(
                      status -> {
                        jdbc.update(
                            "UPDATE axiz_saga SET version=version WHERE saga_id='parallel-0-0'");
                        assertThrows(
                            RuntimeException.class,
                            () -> store.tryAcquire("parallel-0-0", Duration.ofSeconds(20)));
                        status.setRollbackOnly();
                      });
                  try (var lock =
                      store.tryAcquire("parallel-0-0", Duration.ofSeconds(20)).orElseThrow()) {
                    assertThat(lock).isNotNull();
                  }
                });
        assertThat(main.isClosed()).isFalse();
      }
    }
  }

  private static SagaState state(String id) {
    return SagaState.builder()
        .sagaId(id)
        .sagaName("payment")
        .status(SagaStatus.RUNNING)
        .stepIndex(0)
        .context("{}")
        .updatedAt(Instant.EPOCH)
        .version(0)
        .build();
  }
}
