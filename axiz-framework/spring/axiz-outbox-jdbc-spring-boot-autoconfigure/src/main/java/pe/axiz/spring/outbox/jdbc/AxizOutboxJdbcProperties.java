package pe.axiz.spring.outbox.jdbc;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Configuración del esquema y de las sentencias JDBC.
 *
 * @param initializeSchema crea el esquema de la capacidad al arrancar cuando está habilitado
 */
@ConfigurationProperties("axiz.outbox")
public record AxizOutboxJdbcProperties(
    @DefaultValue("EMBEDDED") SchemaInitializer.Mode initializeSchema) {}
