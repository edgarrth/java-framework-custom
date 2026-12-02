package pe.axiz.spring.tokenization.vault.http;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Excepción explícita de TLS para la demostración local de la bóveda.
 *
 * @param allowInsecure permite HTTP únicamente con selector local/test/ci
 */
@ConfigurationProperties("axiz.tokenization.vault.http")
public record VaultHttpProperties(@DefaultValue("false") boolean allowInsecure) {}
