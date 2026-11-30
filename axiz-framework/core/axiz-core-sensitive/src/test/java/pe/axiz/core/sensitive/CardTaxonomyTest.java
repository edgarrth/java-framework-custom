package pe.axiz.core.sensitive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CardTaxonomyTest {
  @Test
  void everyAliasSharesClassificationAndMasking() {
    var keys = SensitiveKeys.defaults();
    for (var category : CardDataCategory.values()) {
      for (String alias : category.aliases()) {
        assertEquals(category, keys.cardData(alias));
        assertEquals(category, keys.cardData("customer_" + alias));
        assertEquals(
            category == CardDataCategory.PAN ? MaskType.CARD : MaskType.FULL,
            keys.find(alias).orElseThrow().mask());
      }
    }
    assertEquals(CardDataCategory.NONE, keys.cardData("panCount"));
    assertEquals(CardDataCategory.NONE, keys.cardData("ordinary"));
    assertEquals(CardDataCategory.NONE, keys.cardData("cuentaBancaria"));
    assertEquals(MaskType.DOCUMENT, keys.find("numeroDeCuenta").orElseThrow().mask());
    assertTrue(CardDataCategory.PIN.authenticationData());
    assertTrue(CardDataCategory.VERIFICATION_CODE.authenticationData());
    assertTrue(CardDataCategory.UNSUPPORTED.authenticationData());
    assertFalse(CardDataCategory.PAN.authenticationData());
    assertFalse(CardDataCategory.NONE.authenticationData());
  }
}
