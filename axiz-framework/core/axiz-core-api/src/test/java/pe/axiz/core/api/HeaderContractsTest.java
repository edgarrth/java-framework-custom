package pe.axiz.core.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class HeaderContractsTest {
  @Test
  void namesAndLengthsMustBeValid() {
    for (String name : new String[] {null, "", " "}) {
      assertThrows(IllegalArgumentException.class, () -> HeaderDefinition.required(name));
    }
    for (int length : new int[] {-1, 0}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new HeaderDefinition("X-Channel", false, null, true, false, length));
    }
    assertNull(new HeaderDefinition("X-Channel", false, null, true, false, 1).validate("a"));
  }

  @Test
  void validatesRequiredOptionalPatternAndExactLengthBoundary() {
    var header = new HeaderDefinition("X-Channel", true, Pattern.compile("[A-Z]+"), true, false, 3);
    assertEquals("Header X-Channel is required", header.validate(null));
    assertEquals("Header X-Channel is required", header.validate(" "));
    assertNull(header.validate("APP"));
    assertEquals("Header X-Channel exceeds 3 characters", header.validate("APPS"));
    assertEquals("Header X-Channel has an invalid format", header.validate("app"));
    var optional = HeaderDefinition.optional("X-Optional");
    assertNull(optional.validate(null));
    assertNull(optional.validate(" "));
    assertNull(optional.validate("any value"));
    assertEquals(256, optional.maxLength());
  }

  @Test
  void modifiersPreserveTheContractAndIdentityIsCaseInsensitive() {
    var original = HeaderDefinition.required("X-Channel");
    var modified = original.withPattern("APP|WEB").asSensitive().notPropagated();
    assertTrue(modified.required());
    assertTrue(modified.sensitive());
    assertFalse(modified.propagate());
    assertEquals(256, modified.maxLength());
    assertEquals("X-Channel", modified.name());
    assertNull(modified.validate("WEB"));
    assertEquals("Header X-Channel has an invalid format", modified.validate("OTHER"));
    assertTrue(original.propagate());
    assertFalse(original.sensitive());
    assertNull(original.pattern());
    assertEquals("x-channel", modified.key());
    assertEquals(modified, HeaderDefinition.optional("x-CHANNEL"));
    assertEquals(modified.hashCode(), HeaderDefinition.optional("x-channel").hashCode());
    assertNotEquals(modified, HeaderDefinition.optional("X-Other"));
    assertNotEquals(modified, null);
    assertNotEquals(modified, "X-Channel");
  }

  @Test
  void catalogsSnapshotDefinitionsRejectAliasesAndCollectAllErrors() {
    var channel = HeaderDefinition.required("X-Channel").withPattern("APP|WEB");
    var definitions = new ArrayList<>(List.of(channel, HeaderDefinition.required("X-Request")));
    var catalog = HeaderCatalog.of(definitions);
    definitions.clear();
    assertEquals(2, catalog.definitions().size());
    assertEquals(channel, catalog.find("x-CHANNEL").orElseThrow());
    assertTrue(catalog.find("X-Missing").isEmpty());
    assertThrows(UnsupportedOperationException.class, () -> catalog.definitions().clear());
    assertThrows(
        IllegalArgumentException.class,
        () -> HeaderCatalog.of(List.of(channel, HeaderDefinition.optional("x-channel"))));
    assertEquals(2, catalog.validate(name -> null).size());
    Map<String, String> values = Map.of("X-Channel", "APP", "X-Request", "request");
    assertTrue(catalog.validate(values::get).isEmpty());
    assertTrue(
        catalog.validate(name -> "invalid").contains("Header X-Channel has an invalid format"));
    assertTrue(HeaderCatalog.empty().definitions().isEmpty());
    assertTrue(HeaderCatalog.empty().validate(name -> null).isEmpty());
    assertTrue(HeaderCatalog.empty().propagated(name -> "value").isEmpty());
  }

  @Test
  void propagationIsAllowlistedAndOmitsAbsentOrBlankValues() {
    var catalog =
        HeaderCatalog.of(
            List.of(
                HeaderDefinition.optional("X-Present"),
                HeaderDefinition.optional("X-Absent"),
                HeaderDefinition.optional("X-Blank"),
                HeaderDefinition.optional("X-Private").notPropagated()));
    Map<String, String> incoming =
        Map.of(
            "X-Present", "value", "X-Blank", " ", "X-Private", "private", "X-Unknown", "unknown");
    assertEquals(Map.of("X-Present", "value"), catalog.propagated(incoming::get));
  }

  @Test
  void credentialsAreNeverLoggedRegardlessOfCase() {
    for (String name :
        List.of("Authorization", "COOKIE", "Set-Cookie", "Proxy-Authorization", "X-Api-Key")) {
      assertTrue(StandardHeaders.isNeverLogged(name));
    }
    assertFalse(StandardHeaders.isNeverLogged("X-Correlation-Id"));
  }
}
