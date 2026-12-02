package pe.axiz.spring.messaging.kafka;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Brokers de Kafka, política de entrega e integración de autenticación seleccionada de forma
 * independiente.
 *
 * @param bootstrapServers brokers explícitos; ausencia conserva los de Spring Kafka
 * @param authentication integración de autenticación seleccionada
 * @param topics topics consumidos
 * @param groupId grupo de consumidores; ausencia usa el nombre de aplicación
 * @param concurrency concurrencia por listener
 * @param deadLetterSuffix sufijo del topic de mensajes fallidos
 * @param sendTimeout límite de entrega
 * @param sendWorkers trabajadores dedicados de envío, de 1 a 64
 * @param sendQueueCapacity admisiones pendientes adicionales, de 0 a 65536
 */
@ConfigurationProperties("axiz.messaging.kafka")
public record AxizMessagingKafkaProperties(
    @Nullable String bootstrapServers,
    @DefaultValue("configured") String authentication,
    @DefaultValue List<String> topics,
    @Nullable String groupId,
    @DefaultValue("1") int concurrency,
    @DefaultValue(".dlq") String deadLetterSuffix,
    @DefaultValue("10s") Duration sendTimeout,
    @DefaultValue("2") Integer sendWorkers,
    @DefaultValue("256") Integer sendQueueCapacity) {
  public AxizMessagingKafkaProperties {
    sendWorkers = Objects.requireNonNullElse(sendWorkers, 2);
    sendQueueCapacity = Objects.requireNonNullElse(sendQueueCapacity, 256);
    topics = List.copyOf(topics);
    if (sendWorkers < 1 || sendWorkers > 64 || sendQueueCapacity < 0 || sendQueueCapacity > 65_536)
      throw new IllegalArgumentException(
          "axiz.messaging.kafka.send-workers debe estar entre 1 y 64; send-queue-capacity entre 0 y 65536");
  }

  /** Construcción con nombre; los defaults de configuración pertenecen al Binder. */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder de un solo uso lógico; cada build devuelve un contrato inmutable. */
  public static final class Builder {
    private @Nullable String bootstrapServers;
    private @Nullable String authentication;
    private @Nullable List<String> topics;
    private @Nullable String groupId;
    private @Nullable Integer concurrency;
    private @Nullable String deadLetterSuffix;
    private @Nullable Duration sendTimeout;
    private @Nullable Integer sendWorkers;
    private @Nullable Integer sendQueueCapacity;

    private Builder() {}

    public Builder bootstrapServers(@Nullable String value) {
      this.bootstrapServers = value;
      return this;
    }

    public Builder authentication(String value) {
      this.authentication = value;
      return this;
    }

    public Builder topics(List<String> value) {
      this.topics = List.copyOf(value);
      return this;
    }

    public Builder groupId(@Nullable String value) {
      this.groupId = value;
      return this;
    }

    public Builder concurrency(int value) {
      this.concurrency = value;
      return this;
    }

    public Builder deadLetterSuffix(String value) {
      this.deadLetterSuffix = value;
      return this;
    }

    public Builder sendTimeout(Duration value) {
      this.sendTimeout = value;
      return this;
    }

    public Builder sendWorkers(int value) {
      this.sendWorkers = value;
      return this;
    }

    public Builder sendQueueCapacity(int value) {
      this.sendQueueCapacity = value;
      return this;
    }

    public AxizMessagingKafkaProperties build() {
      return new AxizMessagingKafkaProperties(
          bootstrapServers,
          Objects.requireNonNull(authentication, "authentication"),
          Objects.requireNonNull(topics, "topics"),
          groupId,
          Objects.requireNonNull(concurrency, "concurrency"),
          Objects.requireNonNull(deadLetterSuffix, "deadLetterSuffix"),
          Objects.requireNonNull(sendTimeout, "sendTimeout"),
          Objects.requireNonNull(sendWorkers, "sendWorkers"),
          Objects.requireNonNull(sendQueueCapacity, "sendQueueCapacity"));
    }
  }
}
