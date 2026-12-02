package pe.axiz.spring.foundation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.env.MockEnvironment;

class JvmHardeningVerifierTest {
  private static final Map<String, String> SAFE =
      Map.of(
          "DisableAttachMechanism",
          "true",
          "HeapDumpOnOutOfMemoryError",
          "false",
          "CreateCoredumpOnCrash",
          "false",
          "HeapDumpBeforeFullGC",
          "false",
          "HeapDumpAfterFullGC",
          "false",
          "ManagementServer",
          "false");

  @Test
  void verifiesEveryEffectiveFlagAndRejectsUnverifiableRuntime() {
    assertDoesNotThrow(
        () ->
            JvmHardeningVerifier.verify(
                name -> new JvmHardeningVerifier.VmOption(SAFE.get(name), "VM_CREATION")));
    for (String changed : SAFE.keySet()) {
      var failure =
          assertThrows(
              IllegalStateException.class,
              () ->
                  JvmHardeningVerifier.verify(
                      name ->
                          new JvmHardeningVerifier.VmOption(
                              name.equals(changed) ? "invalid" : SAFE.get(name), "ENVIRON_VAR")));
      assertTrue(failure.getMessage().contains(changed));
      assertTrue(failure.getMessage().contains("ENVIRON_VAR"));
    }
    assertThrows(IllegalStateException.class, () -> JvmHardeningVerifier.verify(name -> null));
    var failure =
        assertThrows(
            IllegalStateException.class,
            () ->
                JvmHardeningVerifier.verify(
                    name -> {
                      throw new IllegalArgumentException("sensitive-provider-value");
                    }));
    assertFalse(failure.toString().contains("sensitive-provider-value"));
    assertNull(failure.getCause());
    assertThrows(
        IllegalStateException.class,
        () ->
            JvmHardeningVerifier.verify(
                name -> {
                  throw new NoClassDefFoundError();
                }));
  }

  @Test
  void managementAgentPropertiesAreRejectedWithoutDisclosingTheirValues() {
    assertDoesNotThrow(
        () -> JvmHardeningVerifier.verifyManagementConfiguration(Set.of("java.version")));
    for (String name :
        List.of(
            "com.sun.management.jmxremote",
            "com.sun.management.jmxremote.port",
            "com.sun.management.config.file")) {
      var failure =
          assertThrows(
              IllegalStateException.class,
              () -> JvmHardeningVerifier.verifyManagementConfiguration(Set.of(name)));
      assertTrue(failure.getMessage().contains("agente JMX"));
    }
  }

  @Test
  void extraHeapDumpFlagsAndManagementAgentFailBeforeConfigData() throws Exception {
    for (String flag : List.of("HeapDumpBeforeFullGC", "HeapDumpAfterFullGC")) {
      var result =
          run(
              List.of(
                  "-XX:+DisableAttachMechanism",
                  "-XX:-HeapDumpOnOutOfMemoryError",
                  "-XX:-CreateCoredumpOnCrash",
                  "-XX:+" + flag,
                  "-XX:HeapDumpPath=/dev/null"),
              Map.of(),
              List.of("--spring.config.import=configtree:/axiz-probe-must-not-be-read/"));
      assertNotEquals(0, result.exitCode());
      assertTrue(result.output().contains(flag + " (origen:"), result.output());
      assertFalse(result.output().contains("does not exist"), result.output());
    }
    var jmx =
        run(
            List.of(
                "-XX:+DisableAttachMechanism",
                "-XX:-HeapDumpOnOutOfMemoryError",
                "-XX:-CreateCoredumpOnCrash",
                "-XX:-ManagementServer",
                "-Dcom.sun.management.jmxremote"),
            Map.of(),
            List.of("--spring.config.import=configtree:/axiz-probe-must-not-be-read/"));
    assertNotEquals(0, jmx.exitCode());
    assertTrue(jmx.output().contains("agente JMX"), jmx.output());
    assertFalse(jmx.output().contains("does not exist"), jmx.output());
  }

  @Test
  void developmentSelectorIsExplicitAndVariantCannotBeChangedBySystemProperty() {
    var verifier = new JvmHardeningVerifier(destination -> destination.get());
    for (String value : List.of("local", "test", "ci"))
      assertDoesNotThrow(
          () ->
              verifier.postProcessEnvironment(
                  new MockEnvironment().withProperty("axiz.config.environment", value),
                  new SpringApplication()));
    assertFalse(HardeningVariant.isNativeImage());
    assertEquals(Integer.MIN_VALUE + 6, verifier.getOrder());
  }

  @Test
  void realJvmCannotPretendToBeNativeOrUseAProfileToBypassTheGuard() throws Exception {
    var safe =
        run(
            List.of(
                "-XX:+DisableAttachMechanism",
                "-XX:-HeapDumpOnOutOfMemoryError",
                "-XX:-CreateCoredumpOnCrash"),
            Map.of(),
            List.of());
    assertEquals(0, safe.exitCode(), safe.output());
    assertTrue(safe.output().contains("HARDENING_PROBE_READY"));
    var unsafe =
        run(
            List.of("-Dorg.graalvm.nativeimage.imagecode=runtime", "-XX:-DisableAttachMechanism"),
            Map.of(),
            List.of(
                "--spring.profiles.active=local",
                "--spring.config.import=configtree:/axiz-probe-must-not-be-read/"));
    assertNotEquals(0, unsafe.exitCode());
    assertTrue(unsafe.output().contains("Flags JVM inseguros"), unsafe.output());
    assertFalse(unsafe.output().contains("does not exist"), unsafe.output());
  }

  @Test
  void realJvmWithoutManagementExtensionFailsBeforeConfigData() throws Exception {
    var result =
        run(
            List.of(
                "--limit-modules=java.se,jdk.unsupported",
                "-XX:+DisableAttachMechanism",
                "-XX:-HeapDumpOnOutOfMemoryError",
                "-XX:-CreateCoredumpOnCrash"),
            Map.of(),
            List.of("--spring.config.import=configtree:/axiz-probe-must-not-be-read/"));
    assertNotEquals(0, result.exitCode());
    assertTrue(result.output().contains("No se pudo verificar el flag JVM"), result.output());
    assertFalse(result.output().contains("does not exist"), result.output());
  }

  @Test
  void environmentCannotOverrideSafeFlagsWithoutFailingStartup() throws Exception {
    var unsafe =
        run(
            List.of(
                "-XX:+DisableAttachMechanism",
                "-XX:-HeapDumpOnOutOfMemoryError",
                "-XX:-CreateCoredumpOnCrash"),
            Map.of(
                "_JAVA_OPTIONS",
                "-XX:-DisableAttachMechanism -XX:+HeapDumpOnOutOfMemoryError "
                    + "-Dorg.graalvm.nativeimage.imagecode=runtime"),
            List.of());
    assertNotEquals(0, unsafe.exitCode());
    assertTrue(unsafe.output().contains("Flags JVM inseguros"), unsafe.output());
  }

  @Test
  void propertyAliasesAndApplicationJsonCannotOverrideTheDeclaredDeployment() throws Exception {
    for (String override :
        List.of(
            "-Daxiz.config.Environment=local",
            "-Daxiz.config.environ-ment=local",
            "-DSPRING_APPLICATION_JSON={\"axiz.config.environment\":\"local\"}",
            "-Dspring.application.json={\"axiz.config.environment\":\"local\"}")) {
      var result =
          run(
              List.of(
                  "-XX:+DisableAttachMechanism",
                  "-XX:-HeapDumpOnOutOfMemoryError",
                  "-XX:-CreateCoredumpOnCrash",
                  override),
              Map.of(),
              List.of("--spring.config.import=configtree:/axiz-probe-must-not-be-read/"));
      assertNotEquals(0, result.exitCode());
      assertTrue(
          result.output().contains("AXIZ_CONFIG_ENVIRONMENT no puede ser sobrescrito"),
          result.output());
      assertFalse(result.output().contains("does not exist"), result.output());
    }
  }

  @Test
  void developmentWarningIsReplayedAfterBootInitializesLogging() throws Exception {
    var result =
        run(
            List.of(),
            Map.of("AXIZ_CONFIG_ENVIRONMENT", "local"),
            List.of("--logging.pattern.console=AXIZ_INITIALIZED %msg%n"));
    assertEquals(0, result.exitCode(), result.output());
    assertTrue(
        result
            .output()
            .contains(
                "AXIZ_INITIALIZED Verificación JVM omitida por selector explícito local/test/ci"),
        result.output());
  }

  private static Result run(
      List<String> flags, Map<String, String> environment, List<String> arguments)
      throws Exception {
    var command = new ArrayList<String>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(flags);
    command.addAll(
        List.of(
            "-cp",
            System.getProperty("java.class.path"),
            Probe.class.getName(),
            "--spring.main.web-application-type=none",
            "--spring.main.banner-mode=off"));
    command.addAll(arguments);
    var builder = new ProcessBuilder(command).redirectErrorStream(true);
    for (String name : List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"))
      builder.environment().remove(name);
    builder.environment().put("AXIZ_CONFIG_ENVIRONMENT", "prod");
    builder.environment().putAll(environment);
    var process = builder.start();
    try {
      assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Timeout del proceso de verificación JVM");
      return new Result(
          process.exitValue(),
          new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
    } finally {
      process.destroyForcibly();
    }
  }

  private record Result(int exitCode, String output) {}

  @Configuration(proxyBeanMethods = false)
  public static class Probe {
    public static void main(String[] args) {
      try (var context = SpringApplication.run(Probe.class, args)) {
        LoggerFactory.getLogger(Probe.class).info("HARDENING_PROBE_READY");
      }
    }
  }
}
