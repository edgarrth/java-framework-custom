package pe.axiz.spring.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import pe.axiz.spring.foundation.IndependentPoolPolicy;

/** Verifica el enlace real sin bibliotecas opcionales, no solo condiciones con clases presentes. */
class MinimalJdbcClasspathTest {
  @Test
  void dedicatedReserveWorksWithoutHikariReactorJacksonOrMicrometer() throws Exception {
    String classpath =
        Arrays.stream(
                System.getProperty("java.class.path").split(Pattern.quote(File.pathSeparator)))
            .filter(
                path ->
                    !path.matches(
                        ".*(?:HikariCP|reactor-|micrometer-|context-propagation|jackson-).*"))
            .collect(Collectors.joining(File.pathSeparator));
    var process =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp",
                classpath,
                Probe.class.getName())
            .redirectErrorStream(true)
            .start();
    try {
      assertTrue(process.waitFor(30, TimeUnit.SECONDS));
      String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      assertEquals(0, process.exitValue(), output);
    } finally {
      process.destroyForcibly();
    }
  }

  public static final class Probe {
    private Probe() {}

    public static void main(String[] arguments) throws Exception {
      var source = new JdbcDataSource();
      source.setURL("jdbc:h2:mem:minimal");
      var policy = new IndependentPoolPolicy(2, Duration.ofSeconds(5));
      try (var reserved = IndependentJdbcConnections.create(source, source, "sequence", policy)) {
        if (reserved.connections() != source)
          throw new AssertionError("Debe conservar la identidad prestada");
        try (var connection = reserved.connections().getConnection()) {
          if (connection.isClosed()) throw new AssertionError("La conexión debe estar disponible");
        }
      }
      try {
        IndependentJdbcConnections.create(source, null, "sequence", policy);
        throw new AssertionError("Sin Hikari se requiere un recurso dedicado");
      } catch (IllegalArgumentException expected) {
        if (!expected.getMessage().contains("Without Hikari")) throw expected;
      }
      try (var connection = source.getConnection()) {
        if (connection.isClosed())
          throw new AssertionError("El recurso prestado debe seguir disponible");
      }
    }
  }
}
