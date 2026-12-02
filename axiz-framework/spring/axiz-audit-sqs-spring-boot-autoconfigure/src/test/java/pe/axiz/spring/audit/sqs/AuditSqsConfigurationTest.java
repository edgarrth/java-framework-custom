package pe.axiz.spring.audit.sqs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import pe.axiz.adapter.aws.transport.AsyncAwsClients;
import pe.axiz.core.audit.AuditEvent;
import pe.axiz.core.commons.TransactionOutcome;
import pe.axiz.spring.audit.AsyncAuditSink;
import pe.axiz.spring.audit.AsyncStrictAuditSink;
import pe.axiz.spring.audit.AuditSink;
import pe.axiz.spring.audit.StrictAuditSink;
import pe.axiz.spring.aws.AxizAwsIdentityAutoConfiguration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageResponse;

class AuditSqsConfigurationTest {
  private static final String QUEUE = "https://sqs.us-east-1.amazonaws.com/000000000000/audit";
  private static final AutoConfigurations CONFIG =
      AutoConfigurations.of(AxizAuditSqsAutoConfiguration.class);

  @Test
  void propertiesRejectBlankAndUnresolvedDestinations() {
    assertDoesNotThrow(() -> new AxizAuditSqsProperties(null));
    assertThat(new AxizAuditSqsProperties(QUEUE).queueUrl()).isEqualTo(QUEUE);
    for (String value : new String[] {"", " ", "${audit.queue}", "prefix-${audit.queue}"}) {
      assertThrows(IllegalArgumentException.class, () -> new AxizAuditSqsProperties(value));
    }
  }

  @Test
  void absentDestinationDisabledAuditOrAbsentSdkDoNotAllocateClients() {
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(AuditSink.class)
                    .doesNotHaveBean(SqsClient.class));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(AsyncAuditSink.class)
                    .doesNotHaveBean(SqsAsyncClient.class));
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.audit.sqs.queue-url=" + QUEUE, "axiz.audit.enabled=false")
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(AuditSink.class)
                    .doesNotHaveBean(SqsClient.class));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.audit.sqs.queue-url=" + QUEUE, "axiz.audit.enabled=false")
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(AsyncAuditSink.class)
                    .doesNotHaveBean(AsyncAwsClients.class));
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withClassLoader(new FilteredClassLoader(SqsClient.class))
        .withPropertyValues("axiz.audit.sqs.queue-url=" + QUEUE)
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .doesNotHaveBean(AxizAuditSqsAutoConfiguration.class));
  }

  @Test
  void imperativeClientOverrideIsUsedByNormalAndStrictSinks() {
    var client = mock(SqsClient.class);
    when(client.sendMessage(any(SendMessageRequest.class)))
        .thenReturn(SendMessageResponse.builder().messageId("accepted").build());
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withBean("axizAuditSqsClient", SqsClient.class, () -> client)
        .withPropertyValues("axiz.audit.sqs.queue-url=" + QUEUE)
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(SqsClient.class)
                  .hasSingleBean(AuditSink.class)
                  .hasSingleBean(StrictAuditSink.class)
                  .doesNotHaveBean(AsyncAuditSink.class)
                  .doesNotHaveBean(SqsAsyncClient.class);
              assertThat(context.getBean("axizAuditSqsClient")).isSameAs(client);
              assertThat(context.getBean(AuditSink.class).name()).isEqualTo("sqs");
              assertThat(context.getBean(StrictAuditSink.class).publisher())
                  .isSameAs(context.getBean(AuditSink.class).publisher());
              context.getBean(AuditSink.class).publisher().publish(event());
              verify(client)
                  .sendMessage(
                      argThat(
                          (SendMessageRequest request) ->
                              QUEUE.equals(request.queueUrl())
                                  && request.messageBody().contains(AuditEvent.CLOUD_EVENT_TYPE)));
            });
  }

  @Test
  void nativeClientOverrideDoesNotRequireIdentityOrAllocateAnotherPool() {
    var client = mock(SqsAsyncClient.class);
    when(client.sendMessage(any(SendMessageRequest.class)))
        .thenReturn(
            CompletableFuture.completedFuture(
                SendMessageResponse.builder().messageId("accepted").build()));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withBean("axizAuditSqsAsyncClient", SqsAsyncClient.class, () -> client)
        .withPropertyValues("axiz.audit.sqs.queue-url=" + QUEUE)
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(SqsAsyncClient.class)
                  .hasSingleBean(AsyncAuditSink.class)
                  .hasSingleBean(AsyncStrictAuditSink.class)
                  .doesNotHaveBean(AuditSink.class)
                  .doesNotHaveBean(SqsClient.class)
                  .doesNotHaveBean(AsyncAwsClients.class);
              assertThat(context.getBean("axizAuditSqsAsyncClient")).isSameAs(client);
              assertThat(context.getBean(AsyncAuditSink.class).name()).isEqualTo("sqs");
              assertThat(context.getBean(AsyncStrictAuditSink.class).publisher())
                  .isSameAs(context.getBean(AsyncAuditSink.class).publisher());
              context
                  .getBean(AsyncAuditSink.class)
                  .publisher()
                  .publish(event())
                  .toCompletableFuture()
                  .join();
              verify(client)
                  .sendMessage(
                      argThat(
                          (SendMessageRequest request) ->
                              QUEUE.equals(request.queueUrl())
                                  && request.messageBody().contains(AuditEvent.CLOUD_EVENT_TYPE)));
            });
  }

  @Test
  void defaultClientsUseTheSelectedStackAndDedicatedAuditNames() {
    var identity = AutoConfigurations.of(AxizAwsIdentityAutoConfiguration.class);
    AwsCredentialsProvider credentials =
        () -> AwsBasicCredentials.create("test-access", "test-secret");
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withConfiguration(identity)
        .withBean(AwsCredentialsProvider.class, () -> credentials)
        .withPropertyValues("axiz.aws.region=us-east-1", "axiz.audit.sqs.queue-url=" + QUEUE)
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .hasBean("axizAuditSqsClient")
                    .hasSingleBean(AuditSink.class)
                    .doesNotHaveBean(SqsAsyncClient.class));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withConfiguration(identity)
        .withBean(AwsCredentialsProvider.class, () -> credentials)
        .withBean(ObservationRegistry.class, ObservationRegistry::create)
        .withBean(SimpleMeterRegistry.class, SimpleMeterRegistry::new)
        .withPropertyValues("axiz.aws.region=us-east-1", "axiz.audit.sqs.queue-url=" + QUEUE)
        .run(
            context ->
                assertThat(context)
                    .hasNotFailed()
                    .hasBean("axizAuditSqsAsyncClient")
                    .hasSingleBean(AsyncAwsClients.class)
                    .hasSingleBean(AsyncAuditSink.class)
                    .doesNotHaveBean(SqsClient.class));
  }

  private static AuditEvent event() {
    return AuditEvent.builder()
        .id("audit-test")
        .occurredAt(Instant.parse("2026-11-27T12:00:00Z"))
        .service("payments")
        .action("created")
        .resourceType("payment")
        .actor(AuditEvent.Actor.system())
        .outcome(AuditEvent.Outcome.SUCCESS)
        .transactionOutcome(TransactionOutcome.UNKNOWN)
        .operationOutcome(TransactionOutcome.UNKNOWN)
        .build();
  }
}
