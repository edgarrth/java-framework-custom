package pe.axiz.spring.messaging;

import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.ReactiveTransactionManager;
import pe.axiz.core.id.IdGenerator;
import pe.axiz.core.messaging.ConsumerRetryPolicy;
import pe.axiz.core.messaging.Deduplicator;
import pe.axiz.core.messaging.EventDispatcher;
import pe.axiz.core.messaging.EventFactory;
import pe.axiz.core.messaging.EventHandler;
import pe.axiz.core.messaging.EventPublisher;
import pe.axiz.core.messaging.EventRoutes;
import pe.axiz.core.messaging.PayloadCodec;
import pe.axiz.core.messaging.RoutingEventPublisher;
import pe.axiz.core.resilience.Backoff;
import pe.axiz.spring.config.properties.ApplicationIdentityProperties;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.DispatchBoundary;
import pe.axiz.spring.foundation.ReactiveDispatchBoundary;
import pe.axiz.spring.foundation.StrictJson;
import pe.axiz.spring.inbox.properties.AxizInboxProperties;
import pe.axiz.spring.messaging.properties.AxizMessagingProperties;
import tools.jackson.databind.json.JsonMapper;

/**
 * Mensajería CloudEvents: fábrica de sobres, códec JSON, publicador observado enrutado a los
 * adaptadores de broker y el dispatcher sobre todos los beans {@link EventHandler} con reintentos,
 * dead-lettering y deduplicación (starter de inbox).
 */
@AutoConfiguration(
    afterName = {
      "pe.axiz.spring.foundation.AxizFoundationAutoConfiguration",
      "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration",
      "pe.axiz.spring.inbox.AxizInboxAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.messaging.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizMessagingProperties.class,
  AxizJsonProperties.class,
  AxizInboxProperties.class,
  ApplicationIdentityProperties.class
})
public class AxizMessagingAutoConfiguration {

  @Bean
  @ConditionalOnBooleanProperty(
      name = "axiz.messaging.consumer.transactional",
      matchIfMissing = true)
  static TransactionalEventHandlerPostProcessor axizTransactionalEventHandlers(
      ObjectProvider<PlatformTransactionManager> tx,
      ObjectProvider<InboxCompletion> completion,
      ObjectProvider<AxizInboxProperties> inbox) {
    return new TransactionalEventHandlerPostProcessor(
        tx, completion, () -> inbox.getObject().transactional());
  }

  /** Handlers reactivos: transacción, contexto y timeout (servicios reactivos). */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "reactor.core.publisher.Mono")
  static class ReactiveConfiguration {

    @Bean
    static ReactiveEventHandlerPostProcessor axizReactiveEventHandlers(
        ObjectProvider<ReactiveTransactionManager> tx,
        ObjectProvider<AxizMessagingProperties> messaging,
        ObjectProvider<AxizInboxProperties> inbox,
        ObjectProvider<ReactiveInboxCompletion> completion,
        ObjectProvider<ReactiveDispatchBoundary> boundaries) {
      return new ReactiveEventHandlerPostProcessor(tx, messaging, inbox, completion, boundaries);
    }
  }

  @Bean
  @ConditionalOnMissingBean
  EventRoutes axizEventRoutes(AxizMessagingProperties p) {
    return new EventRoutes(p.routes().defaultDestination(), p.routes().byType());
  }

  @Bean
  @ConditionalOnMissingBean
  PayloadCodec axizPayloadCodec(ObjectProvider<JsonMapper> mapper, AxizJsonProperties jsonPolicy) {
    return new JacksonPayloadCodec(mapper.getIfAvailable(() -> StrictJson.mapper(jsonPolicy)));
  }

  @Bean
  @ConditionalOnMissingBean
  EventFactory axizEventFactory(
      AxizMessagingProperties p,
      ApplicationIdentityProperties app,
      PayloadCodec codec,
      ObjectProvider<IdGenerator> ids,
      ObjectProvider<Clock> clock) {
    String source = p.source() != null ? p.source() : "urn:axiz:" + app.nameOrApplication();
    return new EventFactory(
        source,
        p.typePrefix(),
        codec,
        ids.getIfAvailable(IdGenerator::uuidV7),
        clock.getIfAvailable(Clock::systemUTC));
  }

  @Bean
  @ConditionalOnMissingBean
  EventPublisher axizEventPublisher(
      ObjectProvider<EventPublisherAdapter> adapters,
      ObjectProvider<ObservationRegistry> registry,
      AxizMessagingProperties p) {
    List<EventPublisher> list =
        adapters.orderedStream().map(EventPublisherAdapter::publisher).toList();
    return new ObservedEventPublisher(
        new RoutingEventPublisher(list),
        registry.getIfAvailable(() -> ObservationRegistry.NOOP),
        p);
  }

  @Bean
  @ConditionalOnMissingBean
  AxizEvents axizEvents(EventFactory factory, EventPublisher publisher) {
    return new AxizEvents(factory, publisher);
  }

  @Bean
  @ConditionalOnMissingBean
  EventDispatcher axizEventDispatcher(
      AxizMessagingProperties p,
      ApplicationIdentityProperties app,
      ObjectProvider<EventHandler<?>> handlers,
      PayloadCodec codec,
      ObjectProvider<Deduplicator> deduplicator) {
    AxizMessagingProperties.Consumer c = p.consumer();
    String name = c.name() != null ? c.name() : app.nameOrApplication();
    Deduplicator dedup =
        deduplicator.getIfAvailable(
            () -> {
              LoggerFactory.getLogger(AxizMessagingAutoConfiguration.class)
                  .info(
                      "No inbox configured: duplicate deliveries reach the handlers, which must be"
                          + " idempotent");
              return NoDeduplication.INSTANCE;
            });
    ConsumerRetryPolicy retry =
        new ConsumerRetryPolicy(
            c.maxAttempts(),
            Backoff.exponential(c.initialDelay(), c.maxDelay()),
            ConsumerRetryPolicy.defaults().transientFailure());
    EventDispatcher dispatcher =
        new EventDispatcher(
            name, handlers.orderedStream().toList(), codec, dedup, retry, c.ignoreUnknownTypes());
    dispatcher.verifySubscriptions(c.subscriptions());
    return dispatcher;
  }

  @Bean
  @ConditionalOnMissingBean
  ObservedDispatcher axizObservedDispatcher(
      EventDispatcher dispatcher,
      ObjectProvider<ObservationRegistry> registry,
      ObjectProvider<Clock> clock,
      ObjectProvider<DispatchBoundary> boundaries) {
    return new ObservedDispatcher(
        dispatcher,
        registry.getIfAvailable(() -> ObservationRegistry.NOOP),
        clock.getIfAvailable(Clock::systemUTC),
        () -> {
          var scopes = new ArrayList<DispatchBoundary.Scope>();
          try {
            for (var boundary : boundaries.orderedStream().toList()) scopes.add(boundary.open());
          } catch (RuntimeException failure) {
            for (var scope : scopes.reversed()) {
              try {
                scope.close();
              } catch (RuntimeException close) {
                failure.addSuppressed(close);
              }
            }
            throw failure;
          }
          return () -> {
            RuntimeException failure = null;
            for (var scope : scopes.reversed()) {
              try {
                scope.close();
              } catch (RuntimeException close) {
                if (failure == null) failure = close;
                else failure.addSuppressed(close);
              }
            }
            if (failure != null) throw failure;
          };
        });
  }

  /** Acepta todas las entregas; solo se usa cuando no hay ningún inbox configurado. */
  enum NoDeduplication implements Deduplicator {
    INSTANCE;

    @Override
    public Claim claim(String consumer, String eventId) {
      return Claim.acquired(Claim.newToken());
    }

    @Override
    public boolean completed(String consumer, String eventId, String token) {
      return true; // nada que registrar
    }

    @Override
    public boolean failed(String consumer, String eventId, String token) {
      return true; // nada que registrar
    }
  }
}
