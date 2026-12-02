package pe.axiz.spring.r2dbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.pool.ConnectionPoolConfiguration;
import io.r2dbc.spi.Connection;
import io.r2dbc.spi.ConnectionFactory;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import reactor.core.publisher.Mono;

class IndependentR2dbcConnectionsTest {
  @Test
  void reactiveReservationsUseAnIndependentBoundedPoolAndCloseOnlyTheirOwnPool() {
    ConnectionFactory driver = mock(ConnectionFactory.class);
    when(driver.create()).thenAnswer(ignored -> Mono.<Connection>never());
    when(driver.getMetadata()).thenReturn(() -> "test");
    var main =
        new ConnectionPool(
            ConnectionPoolConfiguration.builder(driver).initialSize(0).maxSize(1).build());
    var registry = new SimpleMeterRegistry();
    try (var resources =
        IndependentR2dbcConnections.create(
            main, null, "audit", new IndependentPoolPolicy(2, Duration.ofSeconds(1)))) {
      assertThat(resources.connections()).isInstanceOf(ConnectionPool.class).isNotSameAs(main);
      assertThat(((ConnectionPool) resources.connections()).unwrap()).isSameAs(driver);
      resources.observe(registry).observe(registry);
      assertThat(registry.getMeters()).hasSize(4);
      assertThat(
              registry.get("axiz.r2dbc.connections.max").tag("pool", "axiz-audit").gauge().value())
          .isEqualTo(2d);
      assertThat(registry.get("axiz.r2dbc.connections.pending").gauge().value()).isZero();
    }
    assertThat(registry.getMeters()).isEmpty();
    var closed =
        IndependentR2dbcConnections.create(
            main, null, "closed", new IndependentPoolPolicy(1, Duration.ofSeconds(1)));
    closed.close();
    closed.close();
    assertThrows(IllegalStateException.class, () -> closed.observe(registry));
    assertThat(registry.getMeters()).isEmpty();
    assertThat(main.isDisposed()).isFalse();
    main.dispose();
  }

  @Test
  void borrowedResourcesRemainOwnedByTheCallerAndPolicyIsValidated() throws Exception {
    ConnectionFactory factory = mock(ConnectionFactory.class);
    try (var resources =
        IndependentR2dbcConnections.create(
            factory, factory, "audit", new IndependentPoolPolicy(2, Duration.ofSeconds(1)))) {
      assertThat(resources.connections()).isSameAs(factory);
    }
    for (int size : new int[] {0, 33})
      assertThrows(
          IllegalArgumentException.class,
          () ->
              IndependentR2dbcConnections.create(
                  factory, null, "audit", new IndependentPoolPolicy(size, Duration.ofSeconds(1))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            IndependentR2dbcConnections.create(
                factory, null, "audit", new IndependentPoolPolicy(1, Duration.ofMillis(249))));
  }
}
