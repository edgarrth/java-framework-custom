package pe.axiz.spring.inbox.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Nombre de persistencia compartido por los proveedores de la capacidad.
 *
 * @param table nombre de la tabla usada por el proveedor seleccionado
 */
@ConfigurationProperties("axiz.inbox")
public record AxizInboxStoreProperties(@DefaultValue("axiz_inbox") String table) {}
