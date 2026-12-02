package pe.axiz.spring.sequence.dynamodb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pe.axiz.adapter.sequence.dynamodb.DynamoDbSequenceStore;
import pe.axiz.core.sequence.SequenceStore;
import pe.axiz.spring.aws.AxizAwsIdentityAutoConfiguration;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemResponse;

/** Contadores de secuencias sobre DynamoDB para servicios sin base de datos relacional. */
class SequenceDynamoDbTest {

  @Test
  void sharedTableNameReachesTheAwsRequest() {
    var client = Mockito.mock(DynamoDbClient.class);
    Mockito.when(client.updateItem(ArgumentMatchers.any(UpdateItemRequest.class)))
        .thenReturn(
            UpdateItemResponse.builder()
                .attributes(Map.of("seqValue", AttributeValue.builder().n("10").build()))
                .build());
    runner
        .withBean(DynamoDbClient.class, () -> client)
        .withPropertyValues(
            "axiz.sequence.store=dynamodb",
            "axiz.sequence.table=tenant_sequence",
            "axiz.aws.region=us-east-1")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertEquals(
                  10L, context.getBean(SequenceStore.class).increment("operation", "", 10));
              var request = ArgumentCaptor.forClass(UpdateItemRequest.class);
              Mockito.verify(client).updateItem(request.capture());
              assertEquals("tenant_sequence", request.getValue().tableName());
            });
  }

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(AxizAwsIdentityAutoConfiguration.class))
          .withConfiguration(AutoConfigurations.of(AxizSequenceDynamoDbAutoConfiguration.class));

  @Test
  void theCountersLiveInDynamoDbWithTheConfiguredEndpoint() {
    runner
        .withPropertyValues(
            "axiz.sequence.store=dynamodb",
            "axiz.aws.region=us-east-1",
            "axiz.aws.endpoint=https://localhost:4566")
        .run(
            ctx -> {
              assertThat(ctx.getBean(SequenceStore.class))
                  .isInstanceOf(DynamoDbSequenceStore.class);
              assertEquals(
                  URI.create("https://localhost:4566"),
                  ctx.getBean(DynamoDbClient.class)
                      .serviceClientConfiguration()
                      .endpointOverride()
                      .orElseThrow());
            });
  }

  @Test
  void otherStoresDoNotCreateIt() {
    runner.run(ctx -> assertThat(ctx).doesNotHaveBean(SequenceStore.class));
  }
}
