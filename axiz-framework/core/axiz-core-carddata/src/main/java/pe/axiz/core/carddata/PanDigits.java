package pe.axiz.core.carddata;

import java.nio.CharBuffer;
import java.util.Arrays;
import pe.axiz.core.errors.BusinessException;
import pe.axiz.core.identifiers.CheckDigits;
import pe.axiz.core.sensitive.PanDetector;

/** Operaciones acotadas sobre PAN; el llamador es dueño del buffer canónico devuelto. */
public final class PanDigits {
  private PanDigits() {}

  public static char[] canonical(char[] input) {
    if (input.length > 64) throw invalid();
    char[] digits = new char[input.length];
    try {
      int length = 0;
      for (char c : input) {
        // Equivale a [\\s-] sin UNICODE_CHARACTER_CLASS en el contrato previo de Pan.parse.
        if (c == '-'
            || c == ' '
            || c == '\t'
            || c == '\n'
            || c == '\r'
            || c == '\f'
            || c == '\u000B') continue;
        digits[length++] = c;
      }
      var value = CharBuffer.wrap(digits, 0, length);
      if (length < PanDetector.MIN_DIGITS
          || length > PanDetector.MAX_DIGITS
          || !CheckDigits.allDigits(value)
          || !CheckDigits.luhn(value)) throw invalid();
      return Arrays.copyOf(digits, length);
    } finally {
      Arrays.fill(digits, '\0');
    }
  }

  /** Valida el valor completo antes de producir los únicos metadatos admitidos. */
  public static String last4(char[] input) {
    char[] digits = canonical(input);
    try {
      return new String(digits, digits.length - 4, 4);
    } finally {
      Arrays.fill(digits, '\0');
    }
  }

  private static BusinessException invalid() {
    return new BusinessException(CardDataErrors.INVALID_PAN, "Invalid card number");
  }
}
