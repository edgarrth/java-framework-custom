package pe.axiz.spring.lock.dynamodb;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de dynamodb que conserva sus claves de configuración públicas.
 *
 * @param table nombre de la tabla de persistencia de esta capacidad
 */
@ConfigurationProperties("axiz.lock")
public record AxizLockDynamoDbProperties(@DefaultValue("axiz-locks") String table) {
  public AxizLockDynamoDbProperties {
    if (table == null || table.isBlank())
      throw new IllegalArgumentException("axiz.lock.table must not be blank");
  }
}
