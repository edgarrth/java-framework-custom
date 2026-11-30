package pe.axiz.spring.aws;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Región de proceso compatible con el contrato externo del SDK.
 *
 * @param region región externa; no sustituye una región declarada en axiz.aws.region
 */
@ConfigurationProperties("aws")
public record AwsRegionProperties(@Nullable String region) {}
