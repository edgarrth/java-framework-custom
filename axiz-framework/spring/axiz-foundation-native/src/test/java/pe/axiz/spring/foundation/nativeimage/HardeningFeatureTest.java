package pe.axiz.spring.foundation.nativeimage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.FieldValueTransformer;
import org.junit.jupiter.api.Test;

class HardeningFeatureTest {
  static final class Variant {
    private static final boolean NATIVE_IMAGE = Boolean.parseBoolean("false");
  }

  @Test
  void registersOnlyTheBuilderTransformationWithoutChangingHotSpot() {
    var registered = new AtomicReference<Field>();
    var transformer = new AtomicReference<FieldValueTransformer>();
    var access = access(Variant.class, registered, transformer);
    new HardeningFeature().beforeAnalysis(access);
    assertEquals("NATIVE_IMAGE", registered.get().getName());
    assertEquals(Variant.class, registered.get().getDeclaringClass());
    assertTrue((Boolean) transformer.get().transform(null, Boolean.FALSE));
    assertFalse(Variant.NATIVE_IMAGE);
  }

  @Test
  void refusesMissingOrIncompatibleFoundation() {
    var feature = new HardeningFeature();
    var missing =
        assertThrows(
            IllegalStateException.class,
            () ->
                feature.beforeAnalysis(
                    access(null, new AtomicReference<>(), new AtomicReference<>())));
    assertEquals("La imagen nativa requiere Axiz foundation", missing.getMessage());
    var incompatible =
        assertThrows(
            IllegalStateException.class,
            () ->
                feature.beforeAnalysis(
                    access(String.class, new AtomicReference<>(), new AtomicReference<>())));
    assertEquals(NoSuchFieldException.class, incompatible.getCause().getClass());
  }

  private static Feature.BeforeAnalysisAccess access(
      Class<?> variant,
      AtomicReference<Field> registered,
      AtomicReference<FieldValueTransformer> transformer) {
    return (Feature.BeforeAnalysisAccess)
        Proxy.newProxyInstance(
            Feature.class.getClassLoader(),
            new Class<?>[] {Feature.BeforeAnalysisAccess.class},
            (proxy, method, args) -> {
              if (method.getName().equals("findClassByName")) {
                assertEquals("pe.axiz.spring.foundation.HardeningVariant", args[0]);
                return variant;
              }
              if (method.getName().equals("registerFieldValueTransformer")) {
                registered.set((Field) args[0]);
                transformer.set((FieldValueTransformer) args[1]);
                return null;
              }
              throw new AssertionError("Unexpected builder access: " + method.getName());
            });
  }
}
