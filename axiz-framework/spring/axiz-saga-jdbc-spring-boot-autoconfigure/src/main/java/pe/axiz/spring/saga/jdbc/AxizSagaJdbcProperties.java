package pe.axiz.spring.saga.jdbc;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import pe.axiz.spring.jdbc.SchemaInitializer;

/**
 * Configuración de almacenamiento JDBC; la capacidad neutral de sagas define la política de
 * ejecución.
 *
 * @param table tabla de estados
 * @param initializeSchema inicialización del esquema
 * @param pool reserva independiente para estados y leases
 * @param statementTimeout límite de ejecución de cada sentencia
 */
@ConfigurationProperties("axiz.saga")
public record AxizSagaJdbcProperties(
    @DefaultValue("axiz_saga") String table,
    @DefaultValue("EMBEDDED") SchemaInitializer.Mode initializeSchema,
    @DefaultValue @NestedConfigurationProperty IndependentPoolPolicy pool,
    @DefaultValue("5s") Duration statementTimeout) {
  public AxizSagaJdbcProperties {
    if (statementTimeout == null
        || !statementTimeout.isPositive()
        || statementTimeout.compareTo(Duration.ofMinutes(1)) > 0)
      throw new IllegalArgumentException(
          "axiz.saga.statement-timeout debe ser positivo y no superar 1m");
  }
}
