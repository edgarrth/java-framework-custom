package pe.axiz.extension.cqrs.spring;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.beans.factory.aot.BeanRegistrationAotContribution;
import org.springframework.beans.factory.aot.BeanRegistrationAotProcessor;
import org.springframework.beans.factory.support.RegisteredBean;
import org.springframework.core.ResolvableType;
import pe.axiz.extension.cqrs.CommandHandler;
import pe.axiz.extension.cqrs.IdempotentCommand;
import pe.axiz.extension.cqrs.QueryHandler;
import pe.axiz.extension.cqrs.ReactiveCommandHandler;
import pe.axiz.extension.cqrs.ReactiveQueryHandler;

/**
 * Registra los tipos que Bean Validation inspecciona y los resultados que la idempotencia
 * serializa.
 */
public final class CqrsRequestAotProcessor implements BeanRegistrationAotProcessor {
  @Override
  public @Nullable BeanRegistrationAotContribution processAheadOfTime(RegisteredBean bean) {
    List<Type> types = new ArrayList<>();
    for (Class<?> handler :
        List.of(
            CommandHandler.class,
            QueryHandler.class,
            ReactiveCommandHandler.class,
            ReactiveQueryHandler.class)) {
      var signature = bean.getBeanType().as(handler);
      var request = signature.getGeneric(0);
      if (request.resolve() != null) {
        types.add(bindingType(request));
        if (IdempotentCommand.class.isAssignableFrom(request.toClass())) {
          types.add(bindingType(signature.getGeneric(1)));
        }
      }
    }
    if (types.isEmpty()) return null;
    return (context, code) ->
        new BindingReflectionHintsRegistrar()
            .registerReflectionHints(
                context.getRuntimeHints().reflection(), types.toArray(Type[]::new));
  }

  private static Type bindingType(ResolvableType type) {
    return type.hasGenerics()
        ? ResolvableType.forClassWithGenerics(type.toClass(), type.getGenerics()).getType()
        : type.toClass();
  }
}
