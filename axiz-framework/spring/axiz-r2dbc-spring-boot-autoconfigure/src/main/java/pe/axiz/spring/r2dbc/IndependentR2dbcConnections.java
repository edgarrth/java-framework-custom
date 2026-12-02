package pe.axiz.spring.r2dbc;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.pool.ConnectionPoolConfiguration;
import io.r2dbc.pool.PoolMetrics;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Wrapped;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import org.jspecify.annotations.Nullable;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

/** Posee las conexiones de reserva con independencia del pool de negocio. */
public final class IndependentR2dbcConnections implements AutoCloseable {
  private final ConnectionFactory connections;
  private final @Nullable ConnectionPool owner;
  private final Object lifecycleMonitor = new Object();
  private boolean closed;
  private final List<Meter> meters = new ArrayList<>();
  private @Nullable MeterRegistry registry;
  private final String name;

  private IndependentR2dbcConnections(
      ConnectionFactory connections, @Nullable ConnectionPool owner, String name) {
    this.connections = connections;
    this.owner = owner;
    this.name = name;
  }

  /** Registra métricas de saturación con cardinalidad acotada para el pool propio. */
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "El mismo registro debe retirar las métricas que este recurso registró al cerrarse.")
  public IndependentR2dbcConnections observe(@Nullable MeterRegistry target) {
    synchronized (lifecycleMonitor) {
      if (closed) throw new IllegalStateException("Independent connections are closed");
      if (target == null || owner == null || registry != null) return this;
      PoolMetrics metrics = owner.getMetrics().orElseThrow();
      meters.add(
          Gauge.builder("axiz.r2dbc.connections.active", metrics, PoolMetrics::acquiredSize)
              .tag("pool", name)
              .register(target));
      meters.add(
          Gauge.builder("axiz.r2dbc.connections.idle", metrics, PoolMetrics::idleSize)
              .tag("pool", name)
              .register(target));
      meters.add(
          Gauge.builder("axiz.r2dbc.connections.pending", metrics, PoolMetrics::pendingAcquireSize)
              .tag("pool", name)
              .register(target));
      meters.add(
          Gauge.builder("axiz.r2dbc.connections.max", metrics, PoolMetrics::getMaxAllocatedSize)
              .tag("pool", name)
              .register(target));
      registry = target;
      return this;
    }
  }

  public ConnectionFactory connections() {
    return connections;
  }

  public static IndependentR2dbcConnections create(
      ConnectionFactory source,
      @Nullable ConnectionFactory dedicated,
      String lane,
      IndependentPoolPolicy policy) {
    int maximum = policy.maxSize();
    Duration acquireTimeout = policy.acquireTimeout();
    if (dedicated != null) return new IndependentR2dbcConnections(dedicated, null, "axiz-" + lane);
    var seen = Collections.newSetFromMap(new IdentityHashMap<ConnectionFactory, Boolean>());
    while (source instanceof Wrapped<?> wrapped) {
      if (!seen.add(source))
        throw new IllegalArgumentException("Cyclic reservation connection factory");
      Object target = wrapped.unwrap();
      if (!(target instanceof ConnectionFactory factory))
        throw new IllegalArgumentException("Independent connection factory cannot be unwrapped");
      source = factory;
    }
    var owned =
        new ConnectionPool(
            ConnectionPoolConfiguration.builder(source)
                .name("axiz-" + lane)
                .initialSize(0)
                .maxSize(maximum)
                .maxAcquireTime(acquireTimeout)
                .maxCreateConnectionTime(acquireTimeout)
                .build());
    return new IndependentR2dbcConnections(owned, owned, "axiz-" + lane);
  }

  @Override
  public void close() {
    synchronized (lifecycleMonitor) {
      if (closed) return;
      closed = true;
      if (owner != null) owner.dispose();
      if (registry != null) {
        meters.forEach(registry::remove);
        meters.clear();
      }
    }
  }
}
