package pe.axiz.spring.audit;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.core.audit.AuditSealer;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

/**
 * Configuración de auditoría ({@code axiz.audit.*}).
 *
 * @param pool reserva independiente de conexiones de la capacidad
 * @param mode modo de entrega explícito: ASYNC, DURABLE o SYNC; obligatorio fuera de local/test/ci
 * @param integrity política de sellado y referencia a la clave HMAC
 * @param strict política de entrega confirmada independiente
 * @param async publicación asíncrona con una cola acotada en un hilo virtual
 * @param http auditoría de las solicitudes HTTP entrantes
 * @param durable auditoría de los cambios de negocio escritos en el outbox dentro de su transacción
 * @param enabled activa la autoconfiguración de esta capacidad
 */
@ConfigurationProperties("axiz.audit")
public record AxizAuditProperties(
    @DefaultValue("true") Boolean enabled,
    @DefaultValue @NestedConfigurationProperty IndependentPoolPolicy pool,
    @DefaultValue Async async,
    @DefaultValue Http http,
    @DefaultValue Durable durable,
    @DefaultValue Integrity integrity,
    @DefaultValue Strict strict,
    @Nullable Mode mode) {
  public AxizAuditProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
  }

  /**
   * Cadenas de hash por defecto en local/test/ci; cualquier otro entorno debe usar HMAC, con un
   * secreto Base64 independiente y un id de rotación explícito (una cadena sin clave puede
   * recalcularse).
   *
   * @param hmacKeyId identificador de rotación de la clave HMAC, sin material criptográfico
   * @param hmacSecret referencia al secreto Base64 que contiene la clave HMAC independiente
   * @param mode modalidad de la capacidad, validada antes de usar sus recursos
   */
  public record Integrity(
      @DefaultValue("HASH") AuditSealer.Mode mode,
      @Nullable String hmacSecret,
      @Nullable String hmacKeyId) {
    @Override
    public String toString() {
      return "Integrity[mode=" + mode + ", hmacSecret=<redactado>, hmacKeyId=<redactado>]";
    }

    public Integrity {
      if (mode == AuditSealer.Mode.HMAC) {
        if (hmacSecret == null
            || hmacSecret.isBlank()
            || hmacSecret.contains("${")
            || hmacKeyId == null
            || !hmacKeyId.matches("[A-Za-z0-9_-]{1,64}"))
          throw new IllegalArgumentException(
              "Audit HMAC requires hmac-secret and a valid hmac-key-id");
      } else if (hmacSecret != null || hmacKeyId != null) {
        throw new IllegalArgumentException("Audit HMAC settings require integrity.mode=HMAC");
      }
    }
  }

  /**
   * Ruta confirmada independiente; nunca reutiliza una cola ni el respaldo tolerante de
   * publicación.
   *
   * @param checkpointInterval intervalo entre puntos de control de las cadenas de auditoría
   * @param concurrency máximo de operaciones simultáneas
   * @param enabled activa explícitamente esta función con la condición declarada por su
   *     autoconfiguración
   * @param mode modalidad de la capacidad, validada antes de usar sus recursos
   * @param timeout presupuesto máximo de la operación
   */
  public record Strict(
      @DefaultValue("false") boolean enabled,
      @DefaultValue("DIRECT") StrictMode mode,
      @DefaultValue("2s") Duration timeout,
      @DefaultValue("4") int concurrency,
      @DefaultValue("1m") Duration checkpointInterval) {
    public Strict {
      if (!timeout.isPositive()
          || timeout.compareTo(Duration.ofMinutes(1)) > 0
          || concurrency < 1
          || concurrency > 64
          || checkpointInterval.compareTo(Duration.ofSeconds(1)) < 0
          || checkpointInterval.compareTo(Duration.ofDays(1)) > 0)
        throw new IllegalArgumentException(
            "Invalid strict audit deadline, concurrency or checkpoint interval");
    }
  }

  /** DIRECT exige un destino atestiguado; DURABLE exige un commit independiente en el outbox. */
  public enum StrictMode {
    DIRECT,
    DURABLE
  }

  /** Garantía de entrega y persistencia de los eventos de auditoría. */
  public enum Mode {
    ASYNC,
    DURABLE,
    SYNC
  }

  public Mode effectiveMode() {
    return mode == null ? Mode.ASYNC : mode;
  }

  /**
   * Publicación asíncrona.
   *
   * @param capacity capacidad de la cola; cuando está llena, los eventos van al publicador de log
   *     en lugar de perderse
   * @param offerTimeout tiempo que un invocante espera a que haya espacio en la cola
   * @param deliveryTimeout límite de entrega de cada evento al destino
   */
  public record Async(
      @DefaultValue("10000") int capacity,
      @DefaultValue("50ms") Duration offerTimeout,
      @DefaultValue("10s") Duration deliveryTimeout) {
    @ConstructorBinding
    public Async {
      if (capacity < 1 || offerTimeout.isNegative() || !deliveryTimeout.isPositive())
        throw new IllegalArgumentException("Invalid audit queue bounds");
    }
  }

  /**
   * Auditoría durable para evidencia financiera: las acciones exitosas registradas dentro de una
   * transacción se escriben en el outbox junto con el cambio de negocio (requiere la capacidad de
   * outbox) y las publica su relay; no se pierde nada si el proceso muere después del commit.
   *
   * @param destination destino lógico en el outbox de los eventos de auditoría (ver {@code
   *     axiz.messaging.destinations})
   * @param outsideTransaction {@code async}: los éxitos registrados fuera de una transacción usan
   *     el publicador asíncrono; {@code fail}: se rechazan
   * @param failureConcurrency máximo de publicaciones de fallos simultáneas en la reserva
   *     independiente
   * @param failureTimeout presupuesto de persistencia independiente del evento de fallo
   */
  public record Durable(
      @DefaultValue("audit") String destination,
      @DefaultValue("async") AuditOutsideTransaction outsideTransaction,
      @DefaultValue("2s") Duration failureTimeout,
      @DefaultValue("4") int failureConcurrency) {
    @ConstructorBinding
    public Durable {
      if (destination == null || destination.isBlank() || destination.contains("${"))
        throw new IllegalArgumentException("Audit durable destination must not be blank");
      if (!failureTimeout.isPositive() || failureConcurrency < 1)
        throw new IllegalArgumentException("Invalid durable failure timeout or concurrency");
    }
  }

  /**
   * Auditoría HTTP.
   *
   * @param enabled indica si se auditan las solicitudes
   * @param methods métodos auditados
   * @param includedPaths patrones de ruta auditados
   * @param excludedPaths patrones de ruta que nunca se auditan
   */
  public record Http(
      @DefaultValue("false") boolean enabled,
      @DefaultValue({"POST", "PUT", "PATCH", "DELETE"}) List<String> methods,
      @DefaultValue("/**") List<String> includedPaths,
      @DefaultValue("/actuator/**") List<String> excludedPaths) {
    public Http {
      excludedPaths = List.copyOf(excludedPaths);
      includedPaths = List.copyOf(includedPaths);
      methods = List.copyOf(methods);
    }
  }

  /** Construcción con nombre; los defaults de configuración pertenecen al Binder. */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder de un solo uso lógico; cada build devuelve un contrato inmutable. */
  public static final class Builder {
    private @Nullable Boolean enabled;
    private @Nullable IndependentPoolPolicy pool;
    private @Nullable Async async;
    private @Nullable Http http;
    private @Nullable Durable durable;
    private @Nullable Integrity integrity;
    private @Nullable Strict strict;
    private @Nullable Mode mode;

    private Builder() {}

    public Builder enabled(boolean value) {
      this.enabled = value;
      return this;
    }

    public Builder pool(IndependentPoolPolicy value) {
      this.pool = value;
      return this;
    }

    public Builder async(Async value) {
      this.async = value;
      return this;
    }

    public Builder http(Http value) {
      this.http = value;
      return this;
    }

    public Builder durable(Durable value) {
      this.durable = value;
      return this;
    }

    public Builder integrity(Integrity value) {
      this.integrity = value;
      return this;
    }

    public Builder strict(Strict value) {
      this.strict = value;
      return this;
    }

    public Builder mode(@Nullable Mode value) {
      this.mode = value;
      return this;
    }

    public AxizAuditProperties build() {
      return new AxizAuditProperties(
          Objects.requireNonNull(enabled, "enabled"),
          Objects.requireNonNull(pool, "pool"),
          Objects.requireNonNull(async, "async"),
          Objects.requireNonNull(http, "http"),
          Objects.requireNonNull(durable, "durable"),
          Objects.requireNonNull(integrity, "integrity"),
          Objects.requireNonNull(strict, "strict"),
          mode);
    }
  }
}
