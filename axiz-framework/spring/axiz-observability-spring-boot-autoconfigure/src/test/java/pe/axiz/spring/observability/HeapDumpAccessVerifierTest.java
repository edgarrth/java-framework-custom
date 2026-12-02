package pe.axiz.spring.observability;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

class HeapDumpAccessVerifierTest {
  private final HeapDumpAccessVerifier verifier =
      new HeapDumpAccessVerifier(destination -> destination.get());

  @Test
  void onlyExplicitDevelopmentSelectorsCanReopenHeapDump() {
    for (String selector : new String[] {"local", "test", "ci"}) {
      var env =
          new MockEnvironment()
              .withProperty("axiz.config.environment", selector)
              .withProperty("management.endpoint.heapdump.access", "read-only");
      assertDoesNotThrow(() -> verifier.postProcessEnvironment(env, new SpringApplication()));
    }
    for (String selector : new String[] {"prod", "staging", "typo", ""}) {
      var env =
          new MockEnvironment()
              .withProperty("axiz.config.environment", selector)
              .withProperty("management.endpoint.heapdump.access", "read-only");
      env.setActiveProfiles("local");
      assertThrows(
          IllegalStateException.class,
          () -> verifier.postProcessEnvironment(env, new SpringApplication()));
    }
    assertThrows(
        IllegalStateException.class,
        () ->
            verifier.postProcessEnvironment(
                new MockEnvironment()
                    .withProperty("management.endpoint.heapdump.access", "read-only"),
                new SpringApplication()));
  }

  @Test
  void verifiesEffectiveSpecificDefaultAndMaximumAccess() {
    for (String access : new String[] {"read-only", "unrestricted"}) {
      for (String key :
          new String[] {
            "management.endpoint.heapdump.access", "management.endpoints.access.default"
          }) {
        var env =
            new MockEnvironment()
                .withProperty("axiz.config.environment", "prod")
                .withProperty(key, access);
        var failure =
            assertThrows(
                IllegalStateException.class,
                () -> verifier.postProcessEnvironment(env, new SpringApplication()));
        assertTrue(failure.getMessage().contains("heapdump"));
        env.withProperty("management.endpoints.access.max-permitted", "none");
        assertDoesNotThrow(() -> verifier.postProcessEnvironment(env, new SpringApplication()));
      }
    }
    assertDoesNotThrow(
        () -> verifier.postProcessEnvironment(new MockEnvironment(), new SpringApplication()));
    assertDoesNotThrow(
        () ->
            verifier.postProcessEnvironment(
                new MockEnvironment()
                    .withProperty("management.endpoints.access.default", "unrestricted")
                    .withProperty("management.endpoint.heapdump.access", "none"),
                new SpringApplication()));
    assertThrows(
        IllegalStateException.class,
        () ->
            verifier.postProcessEnvironment(
                new MockEnvironment()
                    .withProperty("management.endpoints.access.max-permitted", "read-only")
                    .withProperty("management.endpoint.heapdump.access", "unrestricted"),
                new SpringApplication()));
  }

  @Test
  void lateSelectorChangesFailAndDevelopmentWarningUsesInitializedLogging() throws Exception {
    for (String selector : List.of("prod", "local")) {
      var builder =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                  "-cp",
                  System.getProperty("java.class.path"),
                  Probe.class.getName(),
                  "--spring.main.web-application-type=none",
                  "--spring.main.banner-mode=off",
                  "--logging.pattern.console=AXIZ_HEAP_LOG %msg%n")
              .redirectErrorStream(true);
      for (String key : List.of("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"))
        builder.environment().remove(key);
      builder.environment().put("AXIZ_CONFIG_ENVIRONMENT", selector);
      var process = builder.start();
      try {
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (selector.equals("prod")) {
          assertTrue(process.exitValue() != 0, output);
          assertTrue(output.contains("AXIZ_CONFIG_ENVIRONMENT no puede ser sobrescrito"), output);
        } else {
          assertTrue(process.exitValue() == 0, output);
          assertTrue(
              output.contains("AXIZ_HEAP_LOG Verificación de acceso heapdump omitida"), output);
        }
      } finally {
        process.destroyForcibly();
      }
    }
  }

  @Configuration(proxyBeanMethods = false)
  public static class Probe {
    public static void main(String[] args) {
      var application = new SpringApplication(Probe.class);
      application.addInitializers(
          context ->
              context
                  .getEnvironment()
                  .getPropertySources()
                  .addFirst(
                      new MapPropertySource(
                          "synthetic-after-config-data",
                          Map.of("axiz.config.environment", "local"))));
      try (var context = application.run(args)) {
        LoggerFactory.getLogger(Probe.class).info("HEAP_PROBE_READY");
      }
    }
  }
}
