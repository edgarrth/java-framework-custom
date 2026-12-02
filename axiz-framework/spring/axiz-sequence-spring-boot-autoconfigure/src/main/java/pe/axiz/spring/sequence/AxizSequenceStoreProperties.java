package pe.axiz.spring.sequence;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Nombre de persistencia compartido por los proveedores de la capacidad.
 *
 * @param table nombre de la tabla usada por el proveedor seleccionado
 */
@ConfigurationProperties("axiz.sequence")
public record AxizSequenceStoreProperties(@DefaultValue("axiz_sequence") String table) {}
