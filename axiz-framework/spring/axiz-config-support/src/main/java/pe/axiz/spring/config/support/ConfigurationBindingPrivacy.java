package pe.axiz.spring.config.support;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindHandlerAdvisor;
import org.springframework.boot.context.properties.bind.AbstractBindHandler;
import org.springframework.boot.context.properties.bind.BindContext;
import org.springframework.boot.context.properties.bind.BindHandler;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.core.env.Environment;

/** Evita que los conversores incorporen valores de configuración Axiz a la cadena de errores. */
public final class ConfigurationBindingPrivacy {
  private ConfigurationBindingPrivacy() {}

  /** Binder de bootstrap con la misma privacidad que los contratos creados como beans. */
  public static Binder binder(Environment environment) {
    return Binder.get(environment, advisor().apply(BindHandler.DEFAULT));
  }

  /** Política registrable en el binding de beans, sin crear ni activar un contexto. */
  public static ConfigurationPropertiesBindHandlerAdvisor advisor() {
    return parent ->
        new AbstractBindHandler(parent) {
          @Override
          public @Nullable Object onFailure(
              ConfigurationPropertyName name,
              Bindable<?> target,
              BindContext context,
              Exception error)
              throws Exception {
            if (!name.toString().startsWith("axiz."))
              return super.onFailure(name, target, context, error);
            boolean conversion = false;
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
              if (cause instanceof InvalidConfiguration invalid) throw invalid;
              if (cause instanceof ConversionFailedException) conversion = true;
            }
            // Los constructores del contrato ya emiten errores sin valores y con la clave precisa.
            if (!conversion) return super.onFailure(name, target, context, error);
            // La causa original puede incluir URI, referencias a claves o el valor que rechazó el
            // conversor.
            throw new InvalidConfiguration(name.toString());
          }
        };
  }

  /** Fallo seguro que conserva exclusivamente el nombre de la propiedad. */
  public static final class InvalidConfiguration extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;

    public InvalidConfiguration(String name) {
      super(
          "Configuración inválida en "
              + name
              + "; revise el tipo y las restricciones documentadas");
    }
  }
}
