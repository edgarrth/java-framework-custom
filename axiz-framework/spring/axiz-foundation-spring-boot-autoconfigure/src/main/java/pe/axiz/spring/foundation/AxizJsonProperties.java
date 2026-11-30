package pe.axiz.spring.foundation;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límites de lectura JSON de los mappers configurados o creados por Axiz.
 *
 * @param maxNumberLength longitud máxima de un número
 * @param maxStringLength longitud máxima de una cadena
 * @param maxNestingDepth profundidad máxima de anidamiento
 */
@ConfigurationProperties("axiz.json")
public record AxizJsonProperties(
    @DefaultValue("100") int maxNumberLength,
    @DefaultValue("1048576") int maxStringLength,
    @DefaultValue("64") int maxNestingDepth) {
  public AxizJsonProperties {
    if (maxNumberLength < 1)
      throw new IllegalArgumentException("axiz.json.max-number-length debe ser positivo");
    if (maxStringLength < 1)
      throw new IllegalArgumentException("axiz.json.max-string-length debe ser positivo");
    if (maxNestingDepth < 1)
      throw new IllegalArgumentException("axiz.json.max-nesting-depth debe ser positivo");
  }
}
