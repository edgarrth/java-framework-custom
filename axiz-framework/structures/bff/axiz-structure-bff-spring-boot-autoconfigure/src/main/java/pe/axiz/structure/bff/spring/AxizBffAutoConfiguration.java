package pe.axiz.structure.bff.spring;

import io.micrometer.context.ContextRegistry;
import io.micrometer.context.ContextSnapshotFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Estilo BFF: composición en paralelo consciente del contexto. Los clientes HTTP (token relay,
 * resiliencia), la caché de lectura y el manejo de canales provienen de los starters compuestos.
 */
@AutoConfiguration
@EnableConfigurationProperties(AxizBffProperties.class)
public class AxizBffAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean
  Compositions axizCompositions(AxizBffProperties properties) {
    ContextSnapshotFactory snapshots =
        ContextSnapshotFactory.builder().contextRegistry(ContextRegistry.getInstance()).build();
    return new Compositions(snapshots, properties.timeout());
  }
}
