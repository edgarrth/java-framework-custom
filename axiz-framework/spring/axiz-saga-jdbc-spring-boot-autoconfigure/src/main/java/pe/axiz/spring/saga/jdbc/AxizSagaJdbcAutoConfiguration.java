package pe.axiz.spring.saga.jdbc;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import pe.axiz.adapter.saga.jdbc.JdbcSagaStateStore;
import pe.axiz.core.saga.SagaStateStore;
import pe.axiz.kit.jdbc.AutoCommitConnectionProvider;
import pe.axiz.spring.jdbc.IndependentJdbcConnections;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Integración JDBC seleccionada explícitamente al instalar el starter del proveedor. El almacén
 * toma prestadas sus propias conexiones con auto-commit: el estado de la saga y los leases de
 * ejecución deben confirmarse y ser visibles para los demás workers de inmediato, se ejecute o no
 * el orquestador dentro de una transacción de la aplicación.
 */
@AutoConfiguration(
    beforeName = "pe.axiz.spring.saga.AxizSagaAutoConfiguration",
    afterName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
@ConditionalOnBooleanProperty(name = "axiz.saga.enabled", matchIfMissing = true)
@ConditionalOnProperty(name = "axiz.saga.store", havingValue = "jdbc", matchIfMissing = true)
@EnableConfigurationProperties(AxizSagaJdbcProperties.class)
@ConditionalOnMissingBean(SagaStateStore.class)
public class AxizSagaJdbcAutoConfiguration {
  @Bean(destroyMethod = "close")
  IndependentJdbcConnections axizSagaConnections(
      DataSource source,
      @Qualifier("axizSagaDataSource") ObjectProvider<DataSource> dedicated,
      ObjectProvider<MeterRegistry> registries,
      AxizSagaJdbcProperties properties) {
    return IndependentJdbcConnections.create(
            source, dedicated.getIfAvailable(), "saga", properties.pool())
        .observe(registries.getIfAvailable());
  }

  @Bean
  SchemaInitializer axizSagaSchema(
      @Qualifier("axizSagaConnections") IndependentJdbcConnections connections,
      AxizSagaJdbcProperties p) {
    return new SchemaInitializer(
        connections.connections(), "saga", p.initializeSchema(), Map.of("axiz_saga", p.table()));
  }

  @Bean
  @ConditionalOnMissingBean
  SagaStateStore axizSagaStateStore(
      @Qualifier("axizSagaConnections") IndependentJdbcConnections connections,
      AxizSagaJdbcProperties p,
      SchemaInitializer axizSagaSchema) {
    return new JdbcSagaStateStore(
        new AutoCommitConnectionProvider(connections.connections()),
        p.table(),
        p.statementTimeout());
  }
}
