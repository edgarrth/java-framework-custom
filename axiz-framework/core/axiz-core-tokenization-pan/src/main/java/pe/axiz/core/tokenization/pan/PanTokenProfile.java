package pe.axiz.core.tokenization.pan;

import java.util.Arrays;
import java.util.Map;
import pe.axiz.core.carddata.PanDigits;
import pe.axiz.core.tokenization.SensitiveValue;
import pe.axiz.core.tokenization.TokenProfile;

/** Validación del PAN y dígitos canónicos; sin persistencia ni algoritmo de cifrado. */
public final class PanTokenProfile implements TokenProfile {
  @Override
  public String id() {
    return "pan.luhn";
  }

  @Override
  public int version() {
    return 1;
  }

  @Override
  public boolean cardData() {
    return true;
  }

  @Override
  public SensitiveValue canonicalize(SensitiveValue input) {
    return input.use(
        chars -> {
          char[] canonical = PanDigits.canonical(chars);
          try {
            return SensitiveValue.of(canonical);
          } finally {
            Arrays.fill(canonical, '\0');
          }
        });
  }

  @Override
  public Map<String, String> metadata(SensitiveValue canonical) {
    return canonical.use(chars -> Map.of("last4", PanDigits.last4(chars)));
  }
}
