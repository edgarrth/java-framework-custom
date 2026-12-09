package pe.axiz.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import pe.axiz.codegen.project.ProjectManifest;
import picocli.CommandLine;

/** Ejecuta la CLI en el mismo proceso con salida capturada y procesos fake. */
final class CliHarness {

  /** Registra los comandos en lugar de ejecutarlos. */
  static final class FakeProcesses implements ProcessRunner {
    final List<List<String>> commands = new ArrayList<>();
    final Set<String> installed;
    int exitCode;
    java.util.function.Consumer<Path> beforeRun = ignored -> {};
    @Nullable IOException failure;

    FakeProcesses(Set<String> installed) {
      this.installed = new java.util.HashSet<>(installed);
    }

    @Override
    public int run(Path directory, List<String> command) throws IOException {
      beforeRun.accept(directory);
      commands.add(command);
      IOException e = failure;
      if (e != null) {
        throw e;
      }
      return exitCode;
    }

    @Override
    public boolean available(String executable) {
      return installed.contains(executable);
    }
  }

  final FakeProcesses processes = new FakeProcesses(Set.of("mvn", "docker"));
  String input = "";
  Map<String, String> env = Map.of();
  // las pruebas se ejecutan con los exports del compilador del jar de la CLI, por lo que
  // google-java-format se ejecuta en el mismo proceso
  boolean javaFormatter = true;
  final StringWriter out = new StringWriter();
  final StringWriter err = new StringWriter();

  int run(String... args) {
    AxizCli.Environment environment =
        new AxizCli.Environment(
            processes,
            new BufferedReader(new StringReader(input)),
            Clock.fixed(Instant.parse("2026-10-01T10:00:00Z"), ZoneOffset.UTC),
            env,
            () -> javaFormatter);
    CommandLine cli = AxizCli.commandLine(environment);
    cli.setOut(new PrintWriter(out, true));
    cli.setErr(new PrintWriter(err, true));
    cli.setColorScheme(CommandLine.Help.defaultColorScheme(CommandLine.Help.Ansi.OFF));
    return cli.execute(args);
  }

  String output() {
    return out + "\n" + err;
  }

  static Path contract(Path dir) throws IOException {
    try (InputStream in = CliHarness.class.getResourceAsStream("/orders.yaml")) {
      Path file = dir.resolve("orders.yaml");
      Files.writeString(file, new String(in.readAllBytes(), StandardCharsets.UTF_8));
      return file;
    }
  }

  /**
   * La versión menor que está {@code steps} por encima de la del proyecto. Las pruebas de upgrade
   * la usan como destino para no coincidir nunca con la versión vigente del framework.
   */
  static String minorAfter(Path project, int steps) throws IOException {
    String[] parts = ProjectManifest.read(project).axizVersion().split("\\.");
    return parts[0] + "." + (Integer.parseInt(parts[1]) + steps) + ".0";
  }

  /** Crea un servicio business en {@code dir} y devuelve su carpeta. */
  static Path service(Path dir, String... extra) throws IOException {
    CliHarness h = new CliHarness();
    List<String> args =
        new ArrayList<>(
            List.of(
                "new",
                "orders",
                "--archetype",
                "business",
                "--openapi",
                contract(dir).toString(),
                "--output",
                dir.toString()));
    args.addAll(List.of(extra));
    int code = h.run(args.toArray(String[]::new));
    if (code != 0) {
      throw new AssertionError(h.output());
    }
    return dir.resolve("orders");
  }
}
