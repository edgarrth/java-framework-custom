package pe.axiz.spring.dynamodb;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Claves de cursor compartidas tomadas de secretos; los ids anteriores se conservan hasta que los
 * clientes puedan reiniciar la paginación.
 *
 * @param currentKeyId identificador de la clave activa para nuevas escrituras
 * @param encrypt cifra el cursor para ocultar sus valores, además de proteger su integridad
 * @param keyIds identificadores de claves aceptadas durante la rotación
 * @param secretPrefix prefijo de las referencias a secretos que almacenan las claves
 */
@ConfigurationProperties("axiz.dynamodb.cursor")
public record AxizDynamoCursorProperties(
    @Nullable String currentKeyId,
    @DefaultValue List<String> keyIds,
    @DefaultValue("cursor-key-") String secretPrefix,
    @DefaultValue("false") boolean encrypt) {
  @Override
  public String toString() {
    return "AxizDynamoCursorProperties[redactado]";
  }

  public AxizDynamoCursorProperties {
    keyIds = List.copyOf(keyIds);
  }
}
