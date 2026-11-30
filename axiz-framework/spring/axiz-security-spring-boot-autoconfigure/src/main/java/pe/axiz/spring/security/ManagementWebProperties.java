package pe.axiz.spring.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Vista del contrato web de Actuator que no requiere su presencia en el classpath.
 *
 * @param basePath ruta raíz de los endpoints de administración
 */
@ConfigurationProperties("management.endpoints.web")
public record ManagementWebProperties(@DefaultValue("/actuator") String basePath) {}
