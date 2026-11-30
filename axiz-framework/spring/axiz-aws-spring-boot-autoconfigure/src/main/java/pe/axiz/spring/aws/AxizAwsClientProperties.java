package pe.axiz.spring.aws;

import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Selección de región y endpoints de los clientes de AWS; no contiene credenciales.
 *
 * @param region región explícita del framework, antes de la región de proceso y la cadena del SDK
 * @param endpoint endpoint global; vacío conserva el endpoint del SDK
 * @param s3 endpoint propio de S3
 * @param sqs endpoint propio de SQS
 * @param sns endpoint propio de SNS
 * @param dynamodb endpoint propio de DynamoDB
 * @param kms endpoint propio de KMS
 * @param secretsmanager endpoint propio de Secrets Manager
 * @param ssm endpoint propio de Parameter Store
 */
@ConfigurationProperties("axiz.aws")
public record AxizAwsClientProperties(
    @Nullable String region,
    @Nullable String endpoint,
    @DefaultValue Endpoint s3,
    @DefaultValue Endpoint sqs,
    @DefaultValue Endpoint sns,
    @DefaultValue Endpoint dynamodb,
    @DefaultValue Endpoint kms,
    @DefaultValue Endpoint secretsmanager,
    @DefaultValue Endpoint ssm) {
  /**
   * Selección por servicio, con prioridad sobre el endpoint global.
   *
   * @param endpoint endpoint opcional; se valida contra la política de transporte al crear el
   *     cliente
   */
  public record Endpoint(@Nullable String endpoint) {
    @Override
    public String toString() {
      return "Endpoint[redactado]";
    }
  }

  @Override
  public String toString() {
    return "AxizAwsClientProperties[redactado]";
  }

  /** Construcción con nombre; los defaults de configuración pertenecen al Binder. */
  public static Builder builder() {
    return new Builder();
  }

  /** Builder de un solo uso lógico; cada build devuelve un contrato inmutable. */
  public static final class Builder {
    private @Nullable String region;
    private @Nullable String endpoint;
    private @Nullable Endpoint s3;
    private @Nullable Endpoint sqs;
    private @Nullable Endpoint sns;
    private @Nullable Endpoint dynamodb;
    private @Nullable Endpoint kms;
    private @Nullable Endpoint secretsmanager;
    private @Nullable Endpoint ssm;

    private Builder() {}

    public Builder region(@Nullable String value) {
      this.region = value;
      return this;
    }

    public Builder endpoint(@Nullable String value) {
      this.endpoint = value;
      return this;
    }

    public Builder s3(Endpoint value) {
      this.s3 = value;
      return this;
    }

    public Builder sqs(Endpoint value) {
      this.sqs = value;
      return this;
    }

    public Builder sns(Endpoint value) {
      this.sns = value;
      return this;
    }

    public Builder dynamodb(Endpoint value) {
      this.dynamodb = value;
      return this;
    }

    public Builder kms(Endpoint value) {
      this.kms = value;
      return this;
    }

    public Builder secretsmanager(Endpoint value) {
      this.secretsmanager = value;
      return this;
    }

    public Builder ssm(Endpoint value) {
      this.ssm = value;
      return this;
    }

    public AxizAwsClientProperties build() {
      return new AxizAwsClientProperties(
          region,
          endpoint,
          Objects.requireNonNull(s3, "s3"),
          Objects.requireNonNull(sqs, "sqs"),
          Objects.requireNonNull(sns, "sns"),
          Objects.requireNonNull(dynamodb, "dynamodb"),
          Objects.requireNonNull(kms, "kms"),
          Objects.requireNonNull(secretsmanager, "secretsmanager"),
          Objects.requireNonNull(ssm, "ssm"));
    }
  }
}
