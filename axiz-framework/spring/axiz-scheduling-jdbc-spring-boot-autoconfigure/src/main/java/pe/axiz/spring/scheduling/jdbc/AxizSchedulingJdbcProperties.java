package pe.axiz.spring.scheduling.jdbc;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Configuración de almacenamiento JDBC para la planificación.
 *
 * @param initializeSchema crea el esquema de la capacidad al arrancar cuando está habilitado
 */
@ConfigurationProperties("axiz.scheduling")
public record AxizSchedulingJdbcProperties(
    @DefaultValue("EMBEDDED") SchemaInitializer.Mode initializeSchema) {}
