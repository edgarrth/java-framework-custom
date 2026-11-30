package pe.axiz.spring.sequence.r2dbc;

import io.micrometer.core.instrument.MeterRegistry;
import io.r2dbc.pool.ConnectionPool;
import io.r2dbc.spi.ConnectionFactory;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import pe.axiz.adapter.sequence.r2dbc.R2dbcSequenceStore;
import pe.axiz.adapter.sequence.r2dbc.ReactiveSequenceStore;
import pe.axiz.core.concurrent.Stages;
import pe.axiz.core.sequence.AsyncSequenceStore;
import pe.axiz.spring.r2dbc.IndependentR2dbcConnections;
import pe.axiz.spring.sequence.AxizSequenceAutoConfiguration;
import pe.axiz.spring.sequence.AxizSequenceProperties;
import pe.axiz.spring.sequence.AxizSequenceStoreProperties;
import pe.axiz.spring.sequence.ReactiveSequences;

/**
 * Las reservas de secuencias de PostgreSQL siguen siendo durables cuando una transacción de negocio
 * hace rollback.
 */
@AutoConfiguration(
    before = AxizSequenceAutoConfiguration.class,
    afterName = "org.springframework.boot.r2dbc.autoconfigure.R2dbcAutoConfiguration")
@ConditionalOnClass({ConnectionFactory.class, ReactiveSequenceStore.class, ConnectionPool.class})
@ConditionalOnBean(ConnectionFactory.class)
@ConditionalOnMissingBean({AsyncSequenceStore.class, ReactiveSequences.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(name = "axiz.sequence.store", havingValue = "r2dbc")
@ConditionalOnBooleanProperty(name = "axiz.sequence.enabled", matchIfMissing = true)
@EnableConfigurationProperties({AxizSequenceStoreProperties.class, AxizSequenceProperties.class})
public class AxizSequenceR2dbcAutoConfiguration {
  @Bean(destroyMethod = "close")
  @ConditionalOnMissingBean(ReactiveSequenceStore.class)
  IndependentR2dbcConnections axizSequenceR2dbcConnections(
      ConnectionFactory source,
      @Qualifier("axizSequenceConnectionFactory") ObjectProvider<ConnectionFactory> dedicated,
      AxizSequenceProperties properties,
      ObjectProvider<MeterRegistry> registries) {
    return IndependentR2dbcConnections.create(
            source, dedicated.getIfAvailable(), "sequence", properties.pool())
        .observe(registries.getIfAvailable());
  }

  @Bean
  @ConditionalOnMissingBean
  ReactiveSequenceStore axizR2dbcSequenceStore(
      @Qualifier("axizSequenceR2dbcConnections") IndependentR2dbcConnections resources,
      AxizSequenceStoreProperties properties) {
    return new R2dbcSequenceStore(resources.connections(), properties.table());
  }

  @Bean
  @ConditionalOnMissingBean
  ReactiveSequences axizR2dbcSequences(
      AxizSequenceProperties properties, ReactiveSequenceStore store, ObjectProvider<Clock> clock) {
    // Una reserva de contador posee intencionalmente su transacción. Este puente privado solo
    // comparte el algoritmo de asignación del JDK; el contrato público de R2DBC sigue siendo Mono y
    // nunca se une a una transacción de negocio ni la transporta mediante CompletionStage.
    return new ReactiveSequences(
        properties,
        (name, period, amount) ->
            Stages.requireValue(store.increment(name, period, amount).toFuture()),
        clock.getIfAvailable(Clock::systemUTC));
  }
}
