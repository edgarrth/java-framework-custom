package pe.axiz.spring.dynamodb;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pe.axiz.adapter.aws.transport.AsyncAwsClients;
import pe.axiz.adapter.observability.aws.AwsObservability;
import pe.axiz.kit.dynamodb.CursorCodec;
import pe.axiz.spring.aws.AwsAsyncResources;
import pe.axiz.spring.aws.AwsCapability;
import pe.axiz.spring.aws.AwsClientConfiguration;
import pe.axiz.spring.aws.AwsIdentity;
import pe.axiz.spring.aws.AwsService;
import pe.axiz.spring.aws.AxizAwsAsyncTransportProperties;
import pe.axiz.spring.aws.AxizAwsCompletionProperties;
import pe.axiz.spring.foundation.ConditionalOnImperativeApplication;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/**
 * Un cliente DynamoDB por aplicación (observado, cadena de credenciales por defecto, región
 * opcional y endpoint de LocalStack tomados de {@code axiz.aws.*}), el cliente mejorado y la
 * fábrica de repositorios.
 */
@EnableConfigurationProperties({AxizAwsCompletionProperties.class, AxizDynamoDbProperties.class})
@AutoConfiguration(
    afterName = "pe.axiz.spring.foundation.AxizFoundationAutoConfiguration",
    beforeName = "io.awspring.cloud.autoconfigure.dynamodb.DynamoDbAutoConfiguration")
@ConditionalOnClass(name = "software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient")
public class AxizDynamoDbAutoConfiguration {

  @Bean(destroyMethod = "close")
  @ConditionalOnMissingBean
  @ConditionalOnImperativeApplication
  DynamoDbClient axizDynamoDbClient(
      AwsClientConfiguration env,
      ObjectProvider<ObservationRegistry> registry,
      AwsIdentity identity) {
    return AwsObservability.configured(
        identity.configure(DynamoDbClient.builder(), AwsService.DYNAMODB, AwsCapability.DYNAMODB),
        registry.getIfAvailable(() -> ObservationRegistry.NOOP),
        env,
        "dynamodb");
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnImperativeApplication
  DynamoDbEnhancedClient axizDynamoDbEnhancedClient(DynamoDbClient client) {
    return DynamoDbEnhancedClient.builder().dynamoDbClient(client).build();
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnImperativeApplication
  DynamoRepositories axizDynamoRepositories(
      DynamoDbEnhancedClient client,
      AxizDynamoDbProperties properties,
      ObjectProvider<CursorCodec> cursors) {
    return new DynamoRepositories(client, properties.tablePrefix(), cursors::getObject);
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "reactor.core.publisher.Mono")
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  @ConditionalOnMissingBean(ReactiveDynamoRepositories.class)
  static class ReactiveConfiguration {
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(DynamoDbAsyncClient.class)
    AsyncAwsClients axizRepositoryAsyncAwsResources(
        AxizAwsCompletionProperties completion,
        ObjectProvider<MeterRegistry> registries,
        AwsIdentity identity,
        AxizAwsAsyncTransportProperties transport) {
      return AwsAsyncResources.create(
          "axizRepositoryAsyncAwsResources",
          completion.workers(),
          completion.queueCapacity(),
          registries.getIfAvailable(),
          identity,
          AwsService.DYNAMODB,
          AwsCapability.DYNAMODB,
          transport.toSettings());
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    DynamoDbAsyncClient axizRepositoryDynamoDbAsyncClient(
        @Qualifier("axizRepositoryAsyncAwsResources") AsyncAwsClients clients,
        AwsClientConfiguration env,
        ObjectProvider<ObservationRegistry> observations) {
      return AwsObservability.configured(
          clients,
          DynamoDbAsyncClient.builder(),
          observations.getIfAvailable(() -> ObservationRegistry.NOOP),
          env,
          "dynamodb");
    }

    @Bean
    ReactiveDynamoRepositories axizReactiveDynamoRepositories(
        DynamoDbAsyncClient client,
        AxizDynamoDbProperties properties,
        ObjectProvider<CursorCodec> cursors) {
      return new ReactiveDynamoRepositories(client, properties.tablePrefix(), cursors::getObject);
    }
  }
}
