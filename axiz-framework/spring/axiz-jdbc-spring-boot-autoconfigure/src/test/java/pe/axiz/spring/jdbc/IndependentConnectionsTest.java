package pe.axiz.spring.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.util.Credentials;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import net.ttddyy.observation.boot.SpringJdbcProxyFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

class IndependentConnectionsTest {
  @Test
  void saturatedBusinessPoolCannotConsumeTheReserveAndOwnershipIsExplicit() throws Exception {
    var settings = new HikariConfig();
    settings.setJdbcUrl("jdbc:h2:mem:independent-reserve");
    settings.setMaximumPoolSize(1);
    settings.setMinimumIdle(0);
    settings.setConnectionTimeout(250);
    var main = new HikariDataSource(settings);
    HikariDataSource reserve;
    try (main;
        var connections =
            IndependentJdbcConnections.create(
                main, null, "audit", new IndependentPoolPolicy(1, Duration.ofMillis(250)))) {
      reserve = (HikariDataSource) connections.connections();
      var metrics = new SimpleMeterRegistry();
      connections.observe(metrics);
      try (var held = main.getConnection();
          var available = reserve.getConnection()) {
        assertThat(main.getHikariPoolMXBean().getActiveConnections()).isEqualTo(1);
        assertThat(reserve.getHikariPoolMXBean().getActiveConnections()).isEqualTo(1);
        assertThat(held).isNotSameAs(available);
        assertThat(
                metrics
                    .get("hikaricp.connections.active")
                    .tag("pool", reserve.getPoolName())
                    .gauge()
                    .value())
            .isEqualTo(1d);
        assertThrows(SQLException.class, main::getConnection);
      }
      main.setCredentials(Credentials.of("rotated", "private"));
      assertThat(reserve.getCredentialsProvider().getCredentials()).isSameAs(main.getCredentials());
    }
    assertThat(reserve.isClosed()).isTrue();
  }

  @Test
  void observedBusinessPoolIsUnwrappedBeforeReservingConnections() throws Exception {
    var config = new HikariConfig();
    config.setJdbcUrl("jdbc:h2:mem:observed-reserve");
    config.setMaximumPoolSize(1);
    config.setMinimumIdle(0);
    try (var main = new HikariDataSource(config)) {
      for (var observed :
          List.of(
              ProxyDataSourceBuilder.create(main).build(),
              ProxyDataSourceBuilder.create(main).buildProxy(),
              ProxyDataSourceBuilder.create(main)
                  .jdbcProxyFactory(new SpringJdbcProxyFactory())
                  .buildProxy())) {
        try (var reserved =
                IndependentJdbcConnections.create(
                    observed, null, "audit", new IndependentPoolPolicy(1, Duration.ofMillis(250)));
            var held = main.getConnection();
            var free = reserved.connections().getConnection()) {
          assertThat(held).isNotSameAs(free);
          assertThat(main.getHikariPoolMXBean().getActiveConnections()).isEqualTo(1);
        }
      }
      assertThat(main.isClosed()).isFalse();
    }
  }

  @Test
  void dedicatedSourcesAreBorrowedAndInvalidBoundsAreRejected() throws Exception {
    var source = new JdbcDataSource();
    source.setURL("jdbc:h2:mem:unpooled-reserve");
    try (var connections =
        IndependentJdbcConnections.create(
            source, source, "saga", new IndependentPoolPolicy(2, Duration.ofSeconds(1)))) {
      assertThat(connections.connections()).isSameAs(source);
    }
    try (var connections =
        IndependentJdbcConnections.create(
            source, null, "saga", new IndependentPoolPolicy(2, Duration.ofSeconds(1)))) {
      var pool = (HikariDataSource) connections.connections();
      assertThat(pool.getMaximumPoolSize()).isEqualTo(2);
      try (var first = pool.getConnection();
          var second = pool.getConnection()) {
        assertThat(first).isNotSameAs(second);
        assertThrows(SQLException.class, pool::getConnection);
      }
    }
    for (int size : new int[] {0, 33})
      assertThrows(
          IllegalArgumentException.class,
          () ->
              IndependentJdbcConnections.create(
                  source, null, "audit", new IndependentPoolPolicy(size, Duration.ofSeconds(1))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            IndependentJdbcConnections.create(
                source, null, "audit", new IndependentPoolPolicy(1, Duration.ofMillis(249))));
  }
}
