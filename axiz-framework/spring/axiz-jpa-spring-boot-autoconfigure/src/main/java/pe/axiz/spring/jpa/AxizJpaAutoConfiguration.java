package pe.axiz.spring.jpa;

import java.lang.reflect.Constructor;
import java.time.Clock;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.AutowiredAnnotationBeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.config.SmartInstantiationAwareBeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import pe.axiz.kit.jpa.AuditListener;
import pe.axiz.kit.jpa.AuditorProvider;
import pe.axiz.kit.jpa.EncryptedConverter;

/**
 * Convenciones de persistencia relacional: auditoría de {@code AuditableEntity} a partir del
 * invocante autenticado y marcas de tiempo UTC del reloj de la aplicación. Las entidades base, el
 * borrado lógico y el bloqueo optimista residen en las clases de entidad; los cambios de esquema
 * pasan por Flyway.
 */
@AutoConfiguration(
    beforeName = "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration")
@ConditionalOnClass(name = "jakarta.persistence.EntityManager")
public class AxizJpaAutoConfiguration {

  /**
   * Hibernate pide a Spring crear los conversores por clase. En AOT esas instancias no pasan por
   * las factorías generadas de beans. Se conserva la selección de constructores de Spring para que
   * el constructor de metadatos no intervenga al leer o escribir atributos cifrados.
   */
  @Bean
  static SmartInstantiationAwareBeanPostProcessor axizEncryptedConverterConstructors(
      ConfigurableListableBeanFactory factory) {
    var selector = new AutowiredAnnotationBeanPostProcessor();
    selector.setBeanFactory(factory);
    return new SmartInstantiationAwareBeanPostProcessor() {
      @Override
      public Constructor<?> @Nullable [] determineCandidateConstructors(
          Class<?> type, String name) {
        return EncryptedConverter.class.isAssignableFrom(type)
            ? selector.determineCandidateConstructors(type, name)
            : null;
      }
    };
  }

  @Bean
  EncryptionContextValidator axizJpaEncryptionContexts(ApplicationContext context) {
    return new EncryptionContextValidator(context);
  }

  @Bean
  @ConditionalOnMissingBean
  AuditorProvider axizAuditorProvider() {
    return new RequestAuditorProvider();
  }

  @Bean
  @ConditionalOnMissingBean
  AuditListener axizAuditListener(AuditorProvider auditor, ObjectProvider<Clock> clock) {
    return new AuditListener(auditor, clock.getIfAvailable(Clock::systemUTC));
  }
}
