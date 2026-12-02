package pe.axiz.core.carddata;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import pe.axiz.core.errors.BusinessException;

class PanDigitsTest {
  @Test
  void sameParsingContractAndIndependentBuffer() {
    for (String text :
        new String[] {"4111111111111111", "4111-1111 1111\t1111", "\n4111111111111111\r\f\u000B"}) {
      char[] input = text.toCharArray();
      char[] result = PanDigits.canonical(input);
      try {
        assertEquals(Pan.parse(text).reveal(), new String(result));
        assertEquals("1111", PanDigits.last4(input));
        assertArrayEquals(text.toCharArray(), input);
        assertNotSame(input, result);
      } finally {
        Arrays.fill(input, '\0');
        Arrays.fill(result, '\0');
      }
    }
  }

  @Test
  void invalidValuesCannotProduceMetadata() {
    for (String text :
        new String[] {
          "",
          "123",
          "4111111111111112",
          "4111+1111+1111+1111",
          "4111a11111111111",
          "0".repeat(20),
          " ".repeat(65)
        }) {
      assertThrows(BusinessException.class, () -> PanDigits.canonical(text.toCharArray()));
      assertThrows(BusinessException.class, () -> PanDigits.last4(text.toCharArray()));
    }
  }
}
