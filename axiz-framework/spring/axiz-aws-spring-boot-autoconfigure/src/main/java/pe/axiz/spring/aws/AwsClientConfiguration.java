package pe.axiz.spring.aws;

import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;

/**
 * Adaptación cerrada del contrato tipado de Spring a las fábricas independientes de Spring. No
 * consulta Environment, no acepta claves arbitrarias y no mantiene valores de credenciales.
 */
public record AwsClientConfiguration(
    AxizAwsClientProperties clients,
    AwsRegionProperties process,
    AwsEnvironmentProperties environment,
    AxizConfigProperties config,
    AxizTransportProperties transport)
    implements Function<String, @Nullable String> {
  @Override
  public @Nullable String apply(String key) {
    return switch (key) {
      case "axiz.aws.region" -> clients.region();
      case "aws.region" -> process.region();
      case "AWS_REGION" -> environment.region();
      case "axiz.aws.endpoint" -> clients.endpoint();
      case "axiz.aws.s3.endpoint" -> clients.s3().endpoint();
      case "axiz.aws.sqs.endpoint" -> clients.sqs().endpoint();
      case "axiz.aws.sns.endpoint" -> clients.sns().endpoint();
      case "axiz.aws.dynamodb.endpoint" -> clients.dynamodb().endpoint();
      case "axiz.aws.kms.endpoint" -> clients.kms().endpoint();
      case "axiz.aws.secretsmanager.endpoint" -> clients.secretsmanager().endpoint();
      case "axiz.aws.ssm.endpoint" -> clients.ssm().endpoint();
      case "axiz.config.environment" -> config.environment();
      case "axiz.transport.allow-plain-http" -> transport.allowPlainHttp();
      default -> null;
    };
  }
}
