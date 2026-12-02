package pe.axiz.codegen;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/** Matriz cerrada de nombres y de comunicación síncrona para los roles de servicio soportados. */
public final class ServiceRoles {
  private ServiceRoles() {}

  public static final String EVENT_PROCESSOR = "event-processor";

  public static final Set<String> ROLES =
      Set.of("business", "core", "gateway", "ux", "support", EVENT_PROCESSOR, "batch");
  private static final Map<String, Set<String>> CALLS =
      Map.of(
          "business",
          Set.of("business", "core", "gateway", "support"),
          "core",
          Set.of("internal-system"),
          "gateway",
          Set.of("external-system"),
          "ux",
          Set.of("business", "support"),
          "support",
          Set.of("commodity-provider"),
          EVENT_PROCESSOR,
          Set.of("business", "core", "gateway", "support"),
          "batch",
          Set.of("business", "core", "gateway", "support"));

  public static void requireCall(String from, String to) {
    if (!CALLS.getOrDefault(from, Set.of()).contains(to))
      throw new IllegalArgumentException(
          "Synchronous call from "
              + from
              + " to "
              + to
              + " is forbidden by the service communication matrix");
  }

  public static boolean validName(String role, String name) {
    if (!Names.isArtifactId(name)) return false;
    String suffix =
        switch (role) {
          case "core", "gateway", "ux", "support", "batch" -> "-" + role;
          case EVENT_PROCESSOR -> "-processor";
          case "business" -> "";
          default -> null;
        };
    if (suffix == null
        || (!suffix.isEmpty() && (!name.endsWith(suffix) || name.length() <= suffix.length())))
      return false;
    String noun = suffix.isEmpty() ? name : name.substring(0, name.length() - suffix.length());
    Set<String> reserved =
        Set.of(
            "crud",
            "business",
            "experience",
            "integration",
            "hexagonal",
            "layered",
            "cqrs",
            "eda",
            "bff",
            "core",
            "gateway",
            "ux",
            "support",
            "processor",
            "batch");
    return Arrays.stream(noun.split("-")).noneMatch(reserved::contains);
  }
}
