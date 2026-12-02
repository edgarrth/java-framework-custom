package pe.axiz.quality.archunit;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaGenericArrayType;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.domain.JavaWildcardType;
import java.util.Map;
import java.util.Set;
import pe.axiz.core.sensitive.CardDataCategory;

/** Inspecciona el valor representado, no cualquier tipo incidental de la firma genérica. */
final class CardRepresentations {
  private static final Set<String> PAN =
      Set.of(
          "pe.axiz.core.carddata.Pan",
          "pe.axiz.core.carddata.TruncatedPan",
          "pe.axiz.core.tokenization.Token",
          "pe.axiz.core.crypto.EncryptedValue",
          "pe.axiz.core.crypto.KeyedHash");

  private CardRepresentations() {}

  static boolean allowed(JavaType type, CardDataCategory category) {
    return allowed(type, category, 0);
  }

  private static boolean allowed(JavaType type, CardDataCategory category, int depth) {
    if (category == CardDataCategory.NONE) return true;
    if (category == CardDataCategory.UNSUPPORTED || depth > 8) return false;
    if (type instanceof JavaGenericArrayType array)
      return allowed(array.getComponentType(), category, depth + 1);
    if (type instanceof JavaClass raw && raw.isArray())
      return allowed(raw.getComponentType(), category, depth + 1);
    if (type instanceof JavaWildcardType wildcard)
      return wildcard.getLowerBounds().isEmpty()
          && !wildcard.getUpperBounds().isEmpty()
          && wildcard.getUpperBounds().stream()
              .allMatch(bound -> allowed(bound, category, depth + 1));
    if (type instanceof JavaParameterizedType parameterized) {
      var args = parameterized.getActualTypeArguments();
      JavaClass raw = type.toErasure();
      if (raw.isAssignableTo(Map.class) && args.size() == 2)
        return (args.getFirst().toErasure().isEnum()
                || allowed(args.getFirst(), category, depth + 1))
            && allowed(args.get(1), category, depth + 1);
      if ((raw.isAssignableTo(Iterable.class) || raw.getName().equals("java.util.Optional"))
          && args.size() == 1) return allowed(args.getFirst(), category, depth + 1);
      return false;
    }
    return switch (category) {
      case PAN -> PAN.contains(type.getName());
      case VERIFICATION_CODE -> type.getName().equals("pe.axiz.core.carddata.CardVerificationCode");
      case PIN -> type.getName().equals("pe.axiz.core.carddata.Pin");
      case NONE -> true;
      case UNSUPPORTED -> false;
    };
  }
}
