package pe.axiz.spring.inbox.jdbc;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Configuración de almacenamiento JDBC para el inbox.
 *
 * @param initializeSchema crea el esquema de la capacidad al arrancar cuando está habilitado
 */
@ConfigurationProperties("axiz.inbox")
public record AxizInboxJdbcProperties(
    @DefaultValue("EMBEDDED") SchemaInitializer.Mode initializeSchema) {}
