package pe.axiz.spring.jdbc;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.util.ClassUtils;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

/** Posee las conexiones de reserva con independencia del pool de negocio. */
public final class IndependentJdbcConnections implements AutoCloseable {
  private final DataSource connections;
  private final @Nullable AutoCloseable owner;

  private IndependentJdbcConnections(DataSource connections, @Nullable AutoCloseable owner) {
    this.connections = connections;
    this.owner = owner;
  }

  /** Añade métricas nativas de saturación; los recursos dedicados conservan su instrumentación. */
  public IndependentJdbcConnections observe(@Nullable MeterRegistry registry) {
    if (registry != null && ClassUtils.isPresent("com.zaxxer.hikari.HikariDataSource", getLoader()))
      Hikari.observe(owner, registry);
    return this;
  }

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP",
      justification =
          "El writer, la cadena y el gestor transaccional deben compartir la identidad del DataSource.")
  public DataSource connections() {
    return connections;
  }

  public static IndependentJdbcConnections create(
      DataSource source,
      @Nullable DataSource dedicated,
      String lane,
      IndependentPoolPolicy policy) {
    int maximum = policy.maxSize();
    Duration acquireTimeout = policy.acquireTimeout();
    if (dedicated != null) return new IndependentJdbcConnections(dedicated, null);
    var seen = Collections.newSetFromMap(new IdentityHashMap<DataSource, Boolean>());
    while (true) {
      if (!seen.add(source)) throw new IllegalArgumentException("Cyclic independent JDBC source");
      if (ClassUtils.isPresent("net.ttddyy.dsproxy.proxy.ProxyJdbcObject", getLoader())
          && ObservedJdbcSource.supports(source)) {
        source = ObservedJdbcSource.target(source);
      } else if (ClassUtils.isPresent("com.zaxxer.hikari.HikariDataSource", getLoader())
          && Hikari.nested(source) != null) {
        source = Objects.requireNonNull(Hikari.nested(source));
      } else break;
    }
    if (ClassUtils.isPresent(
        "com.zaxxer.hikari.HikariDataSource", IndependentJdbcConnections.class.getClassLoader()))
      return Hikari.create(source, lane, maximum, acquireTimeout);
    throw new IllegalArgumentException(
        "Without Hikari, independent connections require an explicitly dedicated DataSource");
  }

  private static ClassLoader getLoader() {
    return IndependentJdbcConnections.class.getClassLoader();
  }

  private static void requireUnpooled(DataSource source) {
    if (!Set.of(
            "org.h2.jdbcx.JdbcDataSource",
            "org.postgresql.ds.PGSimpleDataSource",
            "org.springframework.jdbc.datasource.DriverManagerDataSource",
            "org.springframework.jdbc.datasource.SimpleDriverDataSource")
        .contains(source.getClass().getName()))
      throw new IllegalArgumentException(
          "Custom pooled DataSource requires explicitly dedicated independent connections: "
              + source.getClass().getName());
  }

  @Override
  public void close() throws Exception {
    if (owner != null) owner.close();
  }

  private static final class Hikari {
    static void observe(@Nullable AutoCloseable owner, MeterRegistry registry) {
      if (owner instanceof HikariDataSource pool
          && pool.getMetricsTrackerFactory() == null
          && pool.getMetricRegistry() == null)
        pool.setMetricsTrackerFactory(new MicrometerMetricsTrackerFactory(registry));
    }

    private static @Nullable DataSource nested(DataSource source) {
      if (!(source instanceof HikariDataSource pool)) return null;
      DataSource underlying = pool.getDataSource();
      if (underlying == null) return null;
      underlying = unwrapObserved(underlying);
      return underlying instanceof HikariDataSource ? underlying : null;
    }

    private static DataSource unwrapObserved(DataSource source) {
      var seen = Collections.newSetFromMap(new IdentityHashMap<DataSource, Boolean>());
      while (ClassUtils.isPresent("net.ttddyy.dsproxy.proxy.ProxyJdbcObject", getLoader())
          && ObservedJdbcSource.supports(source)) {
        if (!seen.add(source)) throw new IllegalArgumentException("Cyclic independent JDBC source");
        source = ObservedJdbcSource.target(source);
      }
      return source;
    }

    private static IndependentJdbcConnections create(
        DataSource source, String lane, int maximum, Duration acquireTimeout) {
      if (!(source instanceof HikariDataSource main)) {
        requireUnpooled(source);
        var settings = new HikariConfig();
        settings.setDataSource(source);
        settings.setPoolName("axiz-" + lane);
        settings.setMaximumPoolSize(maximum);
        settings.setMinimumIdle(0);
        settings.setConnectionTimeout(acquireTimeout.toMillis());
        var owned = new HikariDataSource(settings);
        return new IndependentJdbcConnections(owned, owned);
      }
      var settings = new HikariConfig();
      main.copyStateTo(settings);
      if (main.getDataSource() != null) {
        DataSource target = unwrapObserved(main.getDataSource());
        // Rechaza pools desconocidos: clonarlos conservaría la capacidad de negocio.
        requireUnpooled(target);
        settings.setDataSource(target);
      }
      var credentials = main.getCredentialsProvider();
      if (credentials != null) {
        settings.setCredentialsProviderClassName(null);
        settings.setCredentialsProvider(credentials);
      } else if (main.getCredentialsProviderClassName() == null) {
        // Una contraseña rotada en el pool principal también debe usarse para las conexiones nuevas
        // de las capacidades independientes.
        settings.setCredentialsProvider(main::getCredentials);
      }
      settings.setPoolName(main.getPoolName() + "-" + lane);
      settings.setMaximumPoolSize(maximum);
      settings.setMinimumIdle(0);
      settings.setConnectionTimeout(acquireTimeout.toMillis());
      var owned = new HikariDataSource(settings);
      return new IndependentJdbcConnections(owned, owned);
    }
  }
}
