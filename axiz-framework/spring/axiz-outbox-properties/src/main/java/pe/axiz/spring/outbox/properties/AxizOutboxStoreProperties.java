package pe.axiz.spring.outbox.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de persistencia compartida por los proveedores del outbox.
 *
 * @param table tabla de mensajes pendientes de publicación
 * @param auditChainTable tabla con el estado persistente de las cadenas de auditoría
 * @param auditStatementTimeout límite de sentencias para el estado de auditoría
 */
@ConfigurationProperties("axiz.outbox")
public record AxizOutboxStoreProperties(
    @DefaultValue("axiz_outbox") String table,
    @DefaultValue("axiz_audit_chain") String auditChainTable,
    @DefaultValue("2s") Duration auditStatementTimeout) {
  public AxizOutboxStoreProperties {
    if (auditStatementTimeout.isZero()
        || auditStatementTimeout.isNegative()
        || auditStatementTimeout.compareTo(Duration.ofMinutes(1)) > 0)
      throw new IllegalArgumentException(
          "axiz.outbox.audit-statement-timeout debe ser positivo y no mayor a 1m");
  }
}
