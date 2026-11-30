package pe.axiz.spring.messaging.kafka;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaConsumerFactoryCustomizer;
import org.springframework.boot.kafka.autoconfigure.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.util.backoff.FixedBackOff;
import pe.axiz.adapter.messaging.kafka.KafkaEnvelopes;
import pe.axiz.adapter.messaging.kafka.KafkaEventPublisher;
import pe.axiz.adapter.messaging.kafka.KafkaEventRecords;
import pe.axiz.adapter.messaging.kafka.KafkaProducerPolicy;
import pe.axiz.core.commons.net.DataTransportSecurityPolicy;
import pe.axiz.core.messaging.AsyncEventPublisher;
import pe.axiz.core.messaging.EventDispatcher;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.messaging.PayloadException;
import pe.axiz.core.messaging.PublishResult;
import pe.axiz.spring.config.properties.ApplicationIdentityProperties;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;
import pe.axiz.spring.foundation.BoundedAsyncDispatcher;
import pe.axiz.spring.kafka.KafkaConnectionProperties;
import pe.axiz.spring.kafka.KafkaConnectionProperties.ClientKind;
import pe.axiz.spring.kafka.KafkaTransportSecurity;
import pe.axiz.spring.messaging.AsyncEventPublisherAdapter;
import pe.axiz.spring.messaging.ConditionalOnListProperty;
import pe.axiz.spring.messaging.EventPublisherAdapter;
import pe.axiz.spring.messaging.ObservedDispatcher;
import pe.axiz.spring.messaging.properties.AxizMessagingProperties;

/**
 * Amazon MSK: productor idempotente autenticado con IAM para los destinos {@code kafka:}, y
 * contenedores de listeners para {@code axiz.messaging.kafka.topics} con reentrega exponencial y un
 * topic de dead-letter. Se habilita cuando se configuran los bootstrap servers.
 */
@AutoConfiguration(
    beforeName = {
      "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration",
      "pe.axiz.spring.messaging.AxizMessagingAutoConfiguration",
      "pe.axiz.spring.messaging.AxizNativeMessagingAutoConfiguration"
    })
@ConditionalOnClass(
    name = {
      "pe.axiz.adapter.messaging.kafka.KafkaEventPublisher",
      "org.springframework.kafka.core.KafkaTemplate",
      "org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails"
    })
@ConditionalOnExpression(
    "'${axiz.messaging.kafka.bootstrap-servers:${spring.kafka.bootstrap-servers:}}' != ''")
@ConditionalOnBooleanProperty(name = "axiz.messaging.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizMessagingProperties.class,
  AxizMessagingKafkaProperties.class,
  KafkaProperties.class,
  AxizConfigProperties.class,
  AxizTransportProperties.class,
  ApplicationIdentityProperties.class
})
public class AxizMessagingKafkaAutoConfiguration {
  record KafkaSettings(
      KafkaProperties properties, String application, DataTransportSecurityPolicy transport) {}

  @Bean
  KafkaSettings axizMessagingKafkaSettings(
      KafkaProperties properties,
      ApplicationIdentityProperties app,
      AxizConfigProperties config,
      AxizTransportProperties transport) {
    return new KafkaSettings(properties, app.nameOrApplication(), transport.data(config));
  }

  static Map<String, Object> common(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details,
      ClientKind kind) {
    Map<String, Object> props =
        KafkaConnectionProperties.properties(env.properties(), details, kind);
    String selected = p.bootstrapServers();
    String servers =
        selected != null
            ? selected
            : String.join(
                ",",
                servers(
                    Objects.requireNonNull(
                        props.get("bootstrap.servers"), "Kafka bootstrap servers are required")));
    props.put("bootstrap.servers", servers);
    props.put("client.id", env.application());
    if (!"configured".equals(p.authentication())) {
      var selectedAuthentication =
          authentication
              .orderedStream()
              .filter(value -> value.name().equals(p.authentication()))
              .toList();
      if (selectedAuthentication.size() != 1)
        throw new IllegalStateException(
            "Exactly one Kafka authentication integration is required for"
                + " axiz.messaging.kafka.authentication");
      selectedAuthentication.getFirst().configure(props);
    }
    MskAuthentication.validate(servers, "AWS_MSK_IAM".equals(props.get("sasl.mechanism")));
    return props;
  }

  private static List<String> servers(Object value) {
    if (value instanceof List<?> list) return list.stream().map(Object::toString).toList();
    return List.of(
        Objects.requireNonNull(value, "Kafka bootstrap servers are required").toString());
  }

  @Bean
  DefaultKafkaProducerFactoryCustomizer axizKafkaProducerIdentity(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details) {
    return factory ->
        factory.updateConfigs(common(p, env, authentication, details, ClientKind.PRODUCER));
  }

  @Bean
  DefaultKafkaConsumerFactoryCustomizer axizKafkaConsumerIdentity(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details) {
    return factory ->
        factory.updateConfigs(common(p, env, authentication, details, ClientKind.CONSUMER));
  }

  @Bean
  @ConditionalOnMissingBean(KafkaAdmin.class)
  KafkaAdmin axizKafkaAdmin(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details) {
    var properties = common(p, env, authentication, details, ClientKind.ADMIN);
    KafkaTransportSecurity.validate(properties, env.transport());
    var admin = new KafkaAdmin(properties);
    var settings = env.properties().getAdmin();
    var closeTimeout = settings.getCloseTimeout();
    var operationTimeout = settings.getOperationTimeout();
    if (closeTimeout != null) admin.setCloseTimeout(Math.toIntExact(closeTimeout.toSeconds()));
    if (operationTimeout != null)
      admin.setOperationTimeout(Math.toIntExact(operationTimeout.toSeconds()));
    admin.setFatalIfBrokerNotAvailable(settings.isFailFast());
    admin.setModifyTopicConfigs(settings.isModifyTopicConfigs());
    admin.setAutoCreate(settings.isAutoCreate());
    return admin;
  }

  @Bean
  Map<String, Object> axizKafkaProducerProperties(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details) {
    Map<String, Object> props = common(p, env, authentication, details, ClientKind.PRODUCER);
    props.putAll(KafkaProducerPolicy.reliableProducer());
    props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, p.sendTimeout().toMillis());
    props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
    return Map.copyOf(props);
  }

  @Bean(destroyMethod = "close")
  KafkaProducer<String, byte[]> axizKafkaProducer(
      @Qualifier("axizKafkaProducerProperties") Map<String, Object> properties, KafkaSettings env) {
    KafkaTransportSecurity.validate(properties, env.transport());
    return new KafkaProducer<>(properties);
  }

  @Bean
  EventPublisherAdapter axizKafkaPublisherAdapter(
      KafkaProducer<String, byte[]> producer,
      AxizMessagingKafkaProperties p,
      @Qualifier("axizKafkaProducerProperties") Map<String, Object> properties) {
    return new EventPublisherAdapter(
        "kafka",
        new KafkaEventPublisher(
            producer,
            Duration.ofMillis(
                ((Number)
                        Objects.requireNonNull(
                            properties.get(ProducerConfig.MAX_BLOCK_MS_CONFIG),
                            "Producer max.block.ms is required"))
                    .longValue()),
            p.sendTimeout()));
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  BoundedAsyncDispatcher axizKafkaSendDispatcher(
      AxizMessagingKafkaProperties p, ObjectProvider<MeterRegistry> registries) {
    return new BoundedAsyncDispatcher(
        "kafka-events",
        p.sendWorkers(),
        p.sendQueueCapacity(),
        p.sendTimeout(),
        registries.getIfAvailable());
  }

  @Bean
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  AsyncEventPublisherAdapter axizKafkaAsyncPublisherAdapter(
      @Qualifier("axizAsyncKafkaTemplate") KafkaTemplate<String, byte[]> template,
      @Qualifier("axizKafkaSendDispatcher") BoundedAsyncDispatcher sends) {
    return new AsyncEventPublisherAdapter(
        "kafka",
        new AsyncEventPublisher() {
          @Override
          public boolean supports(String destination) {
            return KafkaEventRecords.isDestination(destination);
          }

          @Override
          public CompletionStage<PublishResult> publish(String destination, EventEnvelope event) {
            return sends.submit(
                () ->
                    template
                        .send(KafkaEventRecords.create(destination, event))
                        .thenApply(
                            sent ->
                                new PublishResult(
                                    event.id(),
                                    sent.getRecordMetadata().topic(),
                                    sent.getRecordMetadata().partition()
                                        + "-"
                                        + sent.getRecordMetadata().offset())));
          }
        });
  }

  @Bean(destroyMethod = "destroy")
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  KafkaTemplate<String, byte[]> axizAsyncKafkaTemplate(
      AxizMessagingKafkaProperties p,
      KafkaSettings env,
      ObjectProvider<KafkaClientAuthentication> authentication,
      @Nullable KafkaConnectionDetails details) {
    Map<String, Object> props = common(p, env, authentication, details, ClientKind.PRODUCER);
    props.putAll(KafkaProducerPolicy.reliableProducer());
    props.put(ProducerConfig.CLIENT_ID_CONFIG, props.get("client.id") + "-reactive");
    props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, p.sendTimeout().toMillis());
    KafkaTransportSecurity.validate(props, env.transport());
    var factory =
        new DefaultKafkaProducerFactory<String, byte[]>(
            props, new StringSerializer(), new ByteArraySerializer());
    return new KafkaTemplate<>(factory) {
      @Override
      public void destroy() {
        try {
          super.destroy();
        } finally {
          factory.destroy();
        }
      }
    };
  }

  /** Contenedores de listeners, uno por topic configurado. */
  @Configuration(proxyBeanMethods = false)
  @ConditionalOnListProperty("axiz.messaging.kafka.topics")
  static class ConsumerConfiguration {

    @Bean
    KafkaConsumers axizKafkaConsumers(
        AxizMessagingKafkaProperties p,
        AxizMessagingProperties common,
        KafkaSettings env,
        ObservedDispatcher dispatcher,
        ObjectProvider<KafkaClientAuthentication> authentication,
        @Nullable KafkaConnectionDetails details) {
      Map<String, Object> consumer = common(p, env, authentication, details, ClientKind.CONSUMER);
      consumer.put(
          ConsumerConfig.GROUP_ID_CONFIG, p.groupId() != null ? p.groupId() : env.application());
      consumer.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
      consumer.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
      consumer.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
      KafkaTransportSecurity.validate(consumer, env.transport());
      DefaultKafkaConsumerFactory<String, byte[]> consumers =
          new DefaultKafkaConsumerFactory<>(
              consumer, new StringDeserializer(), new ByteArrayDeserializer());
      Map<String, Object> producer = common(p, env, authentication, details, ClientKind.PRODUCER);
      producer.putAll(KafkaProducerPolicy.reliableProducer());
      KafkaTransportSecurity.validate(producer, env.transport());
      KafkaTemplate<String, byte[]> dlqTemplate =
          new KafkaTemplate<>(
              new DefaultKafkaProducerFactory<>(
                  producer, new StringSerializer(), new ByteArraySerializer()));
      String suffix = p.deadLetterSuffix();
      DeadLetterPublishingRecoverer recoverer =
          new DeadLetterPublishingRecoverer(
              dlqTemplate, (record, ex) -> new TopicPartition(record.topic() + suffix, -1));
      AxizMessagingProperties.Consumer c = common.consumer();
      ExponentialBackOffWithMaxRetries backOff =
          new ExponentialBackOffWithMaxRetries(Math.max(0, c.maxAttempts() - 1));
      backOff.setInitialInterval(c.initialDelay().toMillis());
      backOff.setMultiplier(2.0);
      backOff.setMaxInterval(c.maxDelay().toMillis());
      return new KafkaConsumers(
          p.topics().stream()
              .map(
                  topic -> {
                    ContainerProperties props = new ContainerProperties(topic);
                    props.setObservationEnabled(false);
                    props.setDeliveryAttemptHeader(true);
                    props.setShutdownTimeout(Duration.ofSeconds(30).toMillis());
                    props.setMessageListener(
                        (MessageListener<String, byte[]>) record -> handle(dispatcher, record));
                    DefaultErrorHandler errors = new DefaultErrorHandler(recoverer, backOff);
                    // los registros ocupados esperan el lease del inbox en lugar de consumir el
                    // presupuesto de reintentos
                    errors.setBackOffFunction(
                        (rec, ex) -> deferred(ex) ? deferBackOff(common) : null);
                    errors.setResetStateOnExceptionChange(true);
                    errors.addNotRetryableExceptions(
                        PayloadException.class, DeadLetterException.class);
                    ConcurrentMessageListenerContainer<String, byte[]> container =
                        new ConcurrentMessageListenerContainer<>(consumers, props);
                    container.setConcurrency(p.concurrency());
                    container.setCommonErrorHandler(errors);
                    container.setBeanName("axiz-kafka-" + topic);
                    return container;
                  })
              .toList());
    }

    static void handle(ObservedDispatcher dispatcher, ConsumerRecord<String, byte[]> record) {
      Header h = record.headers().lastHeader("kafka_deliveryAttempt");
      int attempt = h != null && h.value().length == 4 ? ByteBuffer.wrap(h.value()).getInt() : 1;
      EventDispatcher.Outcome outcome =
          dispatcher.dispatch(record.topic(), KafkaEnvelopes.from(record), attempt);
      String where = record.topic() + "@" + record.offset();
      // exhaustivo: una decisión nueva debe indicar cómo trata el contenedor el registro
      @Nullable RuntimeException failure =
          switch (outcome.decision()) {
            case ACK -> null;
            case RETRY -> new RetryLaterException(where);
            case DEFER -> new DeferredException(where);
            case DEAD_LETTER -> new DeadLetterException(where, outcome.failure());
          };
      if (failure != null) {
        throw failure;
      }
    }
  }

  static boolean deferred(@Nullable Throwable ex) {
    for (Throwable t = ex; t != null; t = t.getCause()) {
      if (t instanceof DeferredException) {
        return true;
      }
    }
    return false;
  }

  /**
   * Back-off fijo de los registros ocupados: cada {@code axiz.messaging.consumer.defer-interval}
   * durante un máximo de {@code defer-max-wait} (más largo que el lease del inbox); después, el
   * registro sigue la ruta de fallo (topic de dead-letter).
   */
  static FixedBackOff deferBackOff(AxizMessagingProperties p) {
    AxizMessagingProperties.Consumer c = p.consumer();
    long interval = Math.max(1000, c.deferInterval().toMillis());
    long attempts = Math.max(1, c.deferMaxWait().toMillis() / interval);
    return new FixedBackOff(interval, attempts);
  }

  /** Señala un fallo transitorio: el manejador de errores reentrega con backoff. */
  static final class RetryLaterException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    RetryLaterException(String where) {
      super("Redelivery requested for " + where);
    }
  }

  /**
   * Otra entrega tiene el registro (lease del inbox): se reentrega con su propio back-off fijo, lo
   * bastante largo para sobrevivir al lease, y nunca se envía al topic de dead-letter por estar
   * ocupado.
   */
  static final class DeferredException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    DeferredException(String where) {
      super("Held by another delivery: " + where);
    }
  }

  /** Señala un fallo permanente: el registro va directamente al topic de dead-letter. */
  static final class DeadLetterException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /**
     * El mensaje lleva la descripción del fallo segura para logs, de modo que las cabeceras de
     * excepción del registro de dead-letter indican por qué se movió.
     */
    DeadLetterException(String where, @Nullable String failure) {
      super("Dead-lettering " + where + (failure != null ? ": " + failure : ""));
    }
  }
}
