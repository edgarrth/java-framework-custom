package pe.axiz.spring.inbox.jdbc;

import java.time.Clock;
import java.util.Map;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import pe.axiz.adapter.inbox.jdbc.JdbcInboxStore;
import pe.axiz.core.inbox.InboxStore;
import pe.axiz.spring.inbox.InboxPurger;
import pe.axiz.spring.inbox.properties.AxizInboxProperties;
import pe.axiz.spring.inbox.properties.AxizInboxStoreProperties;
import pe.axiz.spring.jdbc.SchemaInitializer;
import pe.axiz.spring.jdbc.SpringConnectionProvider;
import pe.axiz.spring.messaging.InboxCompletion;

/** Recursos JDBC del inbox; las políticas comunes permanecen en la capacidad base. */
@AutoConfiguration(
    beforeName = "pe.axiz.spring.inbox.AxizInboxAutoConfiguration",
    afterName = {
      "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
      "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
      "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.inbox.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizInboxJdbcProperties.class,
  AxizInboxProperties.class,
  AxizInboxStoreProperties.class
})
@ConditionalOnBean(DataSource.class)
@ConditionalOnProperty(name = "axiz.inbox.store", havingValue = "jdbc", matchIfMissing = true)
public class AxizInboxJdbcAutoConfiguration {

  @Bean
  SchemaInitializer axizInboxSchema(
      DataSource dataSource, AxizInboxJdbcProperties p, AxizInboxStoreProperties store) {
    return new SchemaInitializer(
        dataSource, "inbox", p.initializeSchema(), Map.of("axiz_inbox", store.table()));
  }

  @Bean
  @ConditionalOnMissingBean
  InboxStore axizInboxStore(
      DataSource dataSource, AxizInboxStoreProperties p, SchemaInitializer axizInboxSchema) {
    return new JdbcInboxStore(new SpringConnectionProvider(dataSource), p.table());
  }

  @Bean
  @Nullable InboxCompletion axizJdbcInboxCompletion(
      InboxStore store, ObjectProvider<Clock> clocks) {
    if (!(store instanceof JdbcInboxStore jdbc)
        || !(jdbc.connectionProvider() instanceof SpringConnectionProvider provider)) return null;
    Clock clock = clocks.getIfAvailable(Clock::systemUTC);
    return new InboxCompletion() {
      @Override
      public Object transactionResource() {
        return provider.dataSource();
      }

      @Override
      public boolean complete(String consumer, String key, String owner) {
        return store.markProcessed(consumer, key, owner, clock.instant());
      }
    };
  }

  @Bean
  InboxPurger axizInboxPurger(
      InboxStore store, AxizInboxProperties p, ObjectProvider<Clock> clock) {
    return new InboxPurger(store, p.purgeInterval(), clock.getIfAvailable(Clock::systemUTC));
  }
}
