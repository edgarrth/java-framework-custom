package pe.axiz.quality.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import pe.axiz.core.json.JsonReader;

/** Comprueba la metadata producida por el compilador para todos los módulos del reactor. */
class ConfigurationMetadataTest {
  @Test
  void everyGeneratedPropertyHasADescriptionAndItsDeclaredDefault() throws Exception {
    Path root = Path.of("").toAbsolutePath();
    while (root != null && !Files.isDirectory(root.resolve("platform/axiz-parent-core")))
      root = root.getParent();
    assertNotNull(root);
    Path reactorRoot = root;
    int checked = 0;
    Map<String, Integer> jsonLimits = new HashMap<>();
    Map<String, Path> owners = new HashMap<>();
    Set<String> documentedTypes = new HashSet<>();
    try (var files = Files.walk(root)) {
      for (Path file :
          files.filter(path -> isModuleMetadata(reactorRoot.relativize(path))).toList()) {
        var metadata = JsonReader.parseObject(Files.readString(file));
        if (metadata.get("groups") instanceof List<?> groups) {
          for (Object group : groups) {
            if (((Map<?, ?>) group).get("sourceType") instanceof String type)
              documentedTypes.add(type);
          }
        }
        Object properties = metadata.get("properties");
        if (!(properties instanceof List<?> entries)) continue;
        for (Object entry : entries) {
          Map<?, ?> property = (Map<?, ?>) entry;
          String name = (String) property.get("name");
          Path previousOwner = owners.putIfAbsent(name, file);
          assertTrue(
              previousOwner == null,
              "La propiedad debe tener un único propietario: "
                  + name
                  + " en "
                  + previousOwner
                  + " y "
                  + file);
          assertTrue(
              !name.startsWith("axiz.web.json.max-"),
              "Los límites JSON pertenecen exclusivamente a axiz.json: " + file + ": " + name);
          if (name.startsWith("axiz.json.max-")) jsonLimits.merge(name, 1, Integer::sum);
          String description = (String) property.get("description");
          assertTrue(description != null && !description.isBlank(), file + ": " + name);
          checked++;
          Object source = property.get("sourceType");
          if (!(source instanceof String className) || !className.startsWith("pe.axiz.")) continue;
          Class<?> owner = Class.forName(className);
          if (!owner.isRecord()) continue;
          String leaf = name.substring(name.lastIndexOf('.') + 1);
          for (var component : owner.getRecordComponents()) {
            if (!component
                .getName()
                .replaceAll("([a-z0-9])([A-Z])", "$1-$2")
                .equalsIgnoreCase(leaf)) continue;
            var constructor =
                owner.getDeclaredConstructor(
                    java.util.Arrays.stream(owner.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getType)
                        .toArray(Class<?>[]::new));
            var parameters = constructor.getParameters();
            for (var parameter : parameters) {
              if (!parameter.getName().equals(component.getName())) continue;
              var annotation = parameter.getAnnotation(DefaultValue.class);
              if (annotation != null && annotation.value().length == 1) {
                assertNotNull(property.get("defaultValue"), "Default ausente: " + name);
                if (property.get("defaultValue") instanceof Number number) {
                  assertEquals(
                      0,
                      new java.math.BigDecimal(annotation.value()[0])
                          .compareTo(new java.math.BigDecimal(number.toString())),
                      name);
                } else if (property.get("defaultValue") instanceof List<?> list) {
                  assertEquals(List.of(annotation.value()), list, name);
                } else {
                  assertEquals(
                      annotation.value()[0], String.valueOf(property.get("defaultValue")), name);
                }
              }
            }
          }
        }
      }
    }
    assertTrue(checked >= 350, "La comprobación no debe pasar con un inventario vacío o parcial");
    int typedContracts = 0;
    // Inventario de clases del classpath de arquitectura; no inspecciona anotaciones sobre métodos
    // @Bean.
    for (var type :
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("pe.axiz")) {
      if (type.isAnnotatedWith(ConfigurationProperties.class)) {
        typedContracts++;
        assertTrue(
            documentedTypes.contains(type.getName()),
            "Contrato tipado sin metadata publicada: " + type.getName());
      }
    }
    assertTrue(
        typedContracts >= 80, "El classpath debe incluir los contratos tipados del framework");
    assertEquals(
        Map.of(
            "axiz.json.max-number-length", 1,
            "axiz.json.max-string-length", 1,
            "axiz.json.max-nesting-depth", 1),
        jsonLimits,
        "Cada límite JSON debe publicarse una sola vez con su prefijo propietario");
  }

  private static boolean isModuleMetadata(Path path) {
    if (!path.endsWith("target/classes/META-INF/spring-configuration-metadata.json")) return false;
    int buildDirectories = 0;
    for (Path segment : path) if (segment.toString().equals("target")) buildDirectories++;
    return buildDirectories == 1;
  }

  @Test
  void consumerBuildMetadataDoesNotBecomeAFrameworkOwner() {
    assertTrue(
        isModuleMetadata(
            Path.of("spring/module/target/classes/META-INF/spring-configuration-metadata.json")));
    assertFalse(
        isModuleMetadata(
            Path.of(
                "target/samples/starter/target/classes/META-INF/spring-configuration-metadata.json")));
    assertFalse(
        isModuleMetadata(
            Path.of(
                "codegen/module/target/sample/target/classes/META-INF/spring-configuration-metadata.json")));
  }
}
