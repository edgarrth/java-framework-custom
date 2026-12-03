package pe.axiz.spring.messaging;

import java.lang.reflect.Type;
import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.beans.factory.aot.BeanRegistrationAotContribution;
import org.springframework.beans.factory.aot.BeanRegistrationAotProcessor;
import org.springframework.beans.factory.support.RegisteredBean;
import org.springframework.core.ResolvableType;
import pe.axiz.core.messaging.EventHandler;

/** Registra el binding JSON de los eventos que reciben los handlers del contexto nativo. */
public final class EventPayloadAotProcessor implements BeanRegistrationAotProcessor {

  @Override
  public @Nullable BeanRegistrationAotContribution processAheadOfTime(RegisteredBean bean) {
    ResolvableType payload = bean.getBeanType().as(EventHandler.class).getGeneric(0);
    Class<?> payloadClass = payload.resolve();
    if (payloadClass == null) {
      return null;
    }
    Type type =
        payload.hasGenerics()
            ? ResolvableType.forClassWithGenerics(payloadClass, payload.getGenerics()).getType()
            : payloadClass;
    return (context, code) ->
        new BindingReflectionHintsRegistrar()
            .registerReflectionHints(context.getRuntimeHints().reflection(), type);
  }
}
