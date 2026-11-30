package pe.axiz.spring.sequence.jdbc;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Configuración de almacenamiento JDBC para las secuencias.
 *
 * @param initializeSchema crea el esquema de la capacidad al arrancar cuando está habilitado
 */
@ConfigurationProperties("axiz.sequence")
public record AxizSequenceJdbcProperties(
    @DefaultValue("EMBEDDED") SchemaInitializer.Mode initializeSchema) {}
