package pe.axiz.spring.inbox;

import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pe.axiz.core.inbox.AsyncInboxStore;
import pe.axiz.core.inbox.InboxDeduplicator;
import pe.axiz.core.inbox.InboxStore;
import pe.axiz.core.messaging.Deduplicator;
import pe.axiz.spring.inbox.properties.AxizInboxProperties;

/**
 * Inbox: el dispatcher de mensajería omite los ids de evento que un consumidor ya procesó. El
 * almacenamiento es Aurora (JDBC por defecto, R2DBC para servicios reactivos) o DynamoDB con TTL.
 */
@AutoConfiguration(
    afterName = {
      "pe.axiz.spring.inbox.jdbc.AxizInboxJdbcAutoConfiguration",
      "pe.axiz.spring.inbox.dynamodb.AxizInboxDynamoDbAutoConfiguration",
      "pe.axiz.spring.inbox.r2dbc.AxizInboxR2dbcAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.inbox.enabled", matchIfMissing = true)
@EnableConfigurationProperties(AxizInboxProperties.class)
public class AxizInboxAutoConfiguration {

  /**
   * Hace fallar el arranque (antes de que inicien los consumidores) cuando a la tabla del inbox le
   * falta una columna que esta versión necesita, en lugar de hacer fallar después cada mensaje.
   */
  @Bean
  SmartInitializingSingleton axizInboxSchemaCheck(ObjectProvider<InboxStore> store) {
    return () -> {
      InboxStore selected = store.getIfAvailable();
      if (selected == null)
        throw new IllegalStateException(
            "Inbox requires its selected storage integration or an InboxStore bean");
      selected.verifySchema();
    };
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBean(InboxStore.class)
  Deduplicator axizInboxDeduplicator(
      InboxStore store, AxizInboxProperties p, ObjectProvider<Clock> clock) {
    return new InboxDeduplicator(
        store, p.lease(), p.retention(), clock.getIfAvailable(Clock::systemUTC));
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  static class NativeConfiguration {
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(AsyncInboxStore.class)
    ReactiveInbox axizAsyncInbox(AsyncInboxStore store) {
      return new AsyncInboxFacade(store);
    }
  }
}
