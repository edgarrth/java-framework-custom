package pe.axiz.extension.cqrs.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Política de autorización de mensajes CQRS sin declaración de permisos.
 *
 * @param unprotected política explícita para mensajes sin protección; fail por defecto
 */
@ConfigurationProperties("axiz.cqrs.authorization")
public record AxizCqrsAuthorizationProperties(@DefaultValue("fail") String unprotected) {}
