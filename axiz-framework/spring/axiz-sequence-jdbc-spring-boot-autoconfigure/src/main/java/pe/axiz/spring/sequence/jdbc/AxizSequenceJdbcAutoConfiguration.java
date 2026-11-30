package pe.axiz.spring.sequence.jdbc;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import pe.axiz.adapter.sequence.jdbc.JdbcSequenceStore;
import pe.axiz.core.sequence.SequenceStore;
import pe.axiz.spring.foundation.ConditionalOnImperativeApplication;
import pe.axiz.spring.jdbc.IndependentJdbcConnections;
import pe.axiz.spring.jdbc.SchemaInitializer;
import pe.axiz.spring.jdbc.SpringConnectionProvider;
import pe.axiz.spring.jdbc.SpringTransactionRunner;
import pe.axiz.spring.sequence.AxizSequenceProperties;
import pe.axiz.spring.sequence.AxizSequenceStoreProperties;

/** Recursos JDBC de secuencias; las políticas comunes permanecen en la capacidad base. */
@AutoConfiguration(
    beforeName = "pe.axiz.spring.sequence.AxizSequenceAutoConfiguration",
    afterName = {
      "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
      "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
      "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.sequence.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizSequenceJdbcProperties.class,
  AxizSequenceProperties.class,
  AxizSequenceStoreProperties.class
})
@ConditionalOnImperativeApplication
@ConditionalOnBean({DataSource.class, PlatformTransactionManager.class})
@ConditionalOnMissingBean(SequenceStore.class)
@ConditionalOnProperty(name = "axiz.sequence.store", havingValue = "jdbc", matchIfMissing = true)
public class AxizSequenceJdbcAutoConfiguration {

  @Bean(destroyMethod = "close")
  IndependentJdbcConnections axizSequenceJdbcConnections(
      DataSource source,
      @Qualifier("axizSequenceDataSource") ObjectProvider<DataSource> dedicated,
      AxizSequenceProperties properties,
      ObjectProvider<MeterRegistry> registries) {
    return IndependentJdbcConnections.create(
            source, dedicated.getIfAvailable(), "sequence", properties.pool())
        .observe(registries.getIfAvailable());
  }

  @Bean
  SchemaInitializer axizSequenceSchema(
      @Qualifier("axizSequenceJdbcConnections") IndependentJdbcConnections resources,
      AxizSequenceJdbcProperties p,
      AxizSequenceStoreProperties store) {
    return new SchemaInitializer(
        resources.connections(),
        "sequence",
        p.initializeSchema(),
        Map.of("axiz_sequence", store.table()));
  }

  @Bean
  @ConditionalOnMissingBean
  SequenceStore axizJdbcSequenceStore(
      @Qualifier("axizSequenceJdbcConnections") IndependentJdbcConnections resources,
      AxizSequenceStoreProperties p,
      SchemaInitializer axizSequenceSchema) {
    return new JdbcSequenceStore(
        new SpringConnectionProvider(resources.connections()),
        new SpringTransactionRunner(
            new DataSourceTransactionManager(resources.connections()),
            TransactionDefinition.PROPAGATION_REQUIRES_NEW),
        p.table());
  }
}
