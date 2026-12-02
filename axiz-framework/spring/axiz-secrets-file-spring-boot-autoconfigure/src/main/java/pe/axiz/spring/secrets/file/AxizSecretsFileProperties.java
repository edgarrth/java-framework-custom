package pe.axiz.spring.secrets.file;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Archivos montados y variables de entorno; no se selecciona implícitamente ningún proveedor
 * remoto.
 *
 * @param directory directorio donde se montan los archivos de secretos
 * @param environment habilita la resolución de secretos desde variables de entorno
 */
@ConfigurationProperties("axiz.secrets")
public record AxizSecretsFileProperties(
    @DefaultValue("/var/run/secrets/axiz") String directory,
    @DefaultValue("true") boolean environment) {
  public AxizSecretsFileProperties {
    if (directory.isBlank() || directory.contains("${"))
      throw new IllegalArgumentException("axiz.secrets.directory must not be blank or unresolved");
  }
}
