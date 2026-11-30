package pe.axiz.spring.sequence;

import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.core.sequence.ResetPolicy;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

/**
 * Secuencias de negocio ({@code axiz.sequence.*}), p. ej. números de operación {@code
 * OP-2026-00001234}.
 *
 * @param pool reserva independiente de conexiones de la capacidad
 * @param store {@code jdbc} (Aurora; R2DBC nativo en un servicio reactivo), {@code r2dbc} o {@code
 *     dynamodb}
 * @param sequences secuencias por nombre
 * @param enabled activa la autoconfiguración de esta capacidad
 */
@ConfigurationProperties("axiz.sequence")
public record AxizSequenceProperties(
    @DefaultValue("true") Boolean enabled,
    @DefaultValue @NestedConfigurationProperty IndependentPoolPolicy pool,
    @DefaultValue("jdbc") String store,
    @DefaultValue Map<String, Spec> sequences) {
  public AxizSequenceProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
    sequences = Collections.unmodifiableMap(new LinkedHashMap<>(sequences));
  }

  /**
   * Una secuencia.
   *
   * @param prefix prefijo fijo
   * @param width dígitos rellenados con ceros
   * @param reset periodo de reinicio
   * @param separator separador entre prefijo, periodo y número
   * @param zone zona del periodo
   * @param blockSize valores reservados por viaje de ida y vuelta (puede haber huecos al reiniciar)
   */
  public record Spec(
      @DefaultValue("") String prefix,
      @DefaultValue("8") int width,
      @DefaultValue("NEVER") ResetPolicy reset,
      @DefaultValue("-") String separator,
      @DefaultValue("America/Lima") ZoneId zone,
      @DefaultValue("1") int blockSize) {}
}
