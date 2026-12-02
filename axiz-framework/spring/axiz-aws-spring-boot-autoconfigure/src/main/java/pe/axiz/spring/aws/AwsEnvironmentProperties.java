package pe.axiz.spring.aws;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Name;

/**
 * Contrato de la variable externa del SDK, también para fuentes de propiedades no ambientales.
 *
 * @param region región de AWS_REGION; se usa después de aws.region
 */
@ConfigurationProperties
public record AwsEnvironmentProperties(@Name("aws-region") @Nullable String region) {}
