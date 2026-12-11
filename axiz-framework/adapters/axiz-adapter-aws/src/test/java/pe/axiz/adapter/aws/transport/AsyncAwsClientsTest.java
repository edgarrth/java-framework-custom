package pe.axiz.adapter.aws.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import pe.axiz.adapter.aws.identity.AwsCredentialSource;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientAsyncConfiguration;
import software.amazon.awssdk.core.client.config.SdkAdvancedAsyncClientOption;
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClientBuilder;

/**
 * Configuración del cliente asíncrono y enlace de la instrumentación de finalizaciones, sin red: la
 * petición real sobre Netty la cubre StandaloneAsyncAwsIT.
 */
class AsyncAwsClientsTest {
  private static final URI ENDPOINT = URI.create("http://localhost:4566");

  @Test
  void configuredClientUsesTheDeclaredEndpointAndDefaultTimeouts() {
    try (var owner = owner(2, 256);
        var client = owner.configured(DynamoDbAsyncClient.builder(), this::local, "dynamodb")) {
      var configuration = client.serviceClientConfiguration();
      assertEquals(Optional.of(ENDPOINT), configuration.endpointOverride());
      assertEquals(
          Optional.of(Duration.ofSeconds(60)),
          configuration.overrideConfiguration().apiCallTimeout());
    }
  }

  @Test
  void apiCallTimeoutMustBePositiveAndBoundsEachAttempt() {
    try (var owner = owner(2, 256)) {
      assertThrows(
          IllegalArgumentException.class,
          () ->
              owner.configured(
                  DynamoDbAsyncClient.builder(), this::local, "dynamodb", Duration.ZERO));
      try (var client =
          owner.configured(
              DynamoDbAsyncClient.builder(), this::local, "dynamodb", Duration.ofSeconds(5))) {
        var overrides = client.serviceClientConfiguration().overrideConfiguration();
        assertEquals(Optional.of(Duration.ofSeconds(5)), overrides.apiCallTimeout());
        assertEquals(Optional.of(Duration.ofSeconds(5)), overrides.apiCallAttemptTimeout());
      }
    }
  }

  @Test
  void replacingTheBindingClosesThePreviousOneAndRoutesCompletionsToTheNewOne() throws Exception {
    var executor = new AtomicReference<Executor>();
    try (var owner = owner(1, 4);
        var client = owner.configured(capturing(executor), this::local, "dynamodb")) {
      var first = new Recording();
      var second = new Recording();
      var pool = new AtomicReference<CompletionPool>();
      owner.observeCompletions(ignored -> first);
      owner.observeCompletions(
          current -> {
            pool.set(current);
            return second;
          });
      assertEquals(1, first.closes.get());

      var running = new CountDownLatch(1);
      var release = new CountDownLatch(1);
      executor
          .get()
          .execute(
              () -> {
                running.countDown();
                await(release);
              });
      executor.get().execute(() -> {});
      assertTrue(running.await(10, TimeUnit.SECONDS));
      assertEquals(1, pool.get().getActiveCount());
      assertEquals(1, pool.get().getQueueSize());
      release.countDown();

      assertTrue(second.completions.await(10, TimeUnit.SECONDS));
      assertEquals(0, first.completed.get());
    }
  }

  private AsyncAwsClients owner(int workers, int queueCapacity) {
    return new AsyncAwsClients(
        AwsCredentialSource.borrowed(
            StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test"))),
        Clock.systemUTC(),
        Duration.ofMinutes(1),
        workers,
        queueCapacity,
        AsyncAwsTransportSettings.defaults());
  }

  private @Nullable String local(String key) {
    return switch (key) {
      case "axiz.aws.region" -> "us-east-1";
      case "axiz.config.environment" -> "test";
      case "axiz.transport.allow-plain-http" -> "true";
      case "axiz.aws.endpoint" -> ENDPOINT.toString();
      default -> null;
    };
  }

  /** Builder real que además entrega el ejecutor de finalizaciones que recibe el SDK. */
  private static DynamoDbAsyncClientBuilder capturing(AtomicReference<Executor> executor) {
    var real = DynamoDbAsyncClient.builder();
    return (DynamoDbAsyncClientBuilder)
        Proxy.newProxyInstance(
            AsyncAwsClientsTest.class.getClassLoader(),
            new Class<?>[] {DynamoDbAsyncClientBuilder.class},
            (proxy, method, args) -> {
              if (method.getName().equals("asyncConfiguration") && args != null) {
                executor.set(
                    asyncConfiguration(args[0])
                        .advancedOption(SdkAdvancedAsyncClientOption.FUTURE_COMPLETION_EXECUTOR));
              }
              try {
                Object result = method.invoke(real, args);
                return result == real ? proxy : result;
              } catch (InvocationTargetException failure) {
                throw failure.getCause();
              }
            });
  }

  /**
   * La configuración que recibe {@code asyncConfiguration} en cualquiera de sus dos sobrecargas.
   */
  // El proxy recibe el argumento con el tipo genérico borrado. La única sobrecarga de
  // asyncConfiguration que acepta un Consumer lo declara como
  // Consumer<ClientAsyncConfiguration.Builder>,
  // así que la conversión no puede fallar.
  @SuppressWarnings("unchecked")
  private static ClientAsyncConfiguration asyncConfiguration(Object argument) {
    if (argument instanceof ClientAsyncConfiguration configuration) return configuration;
    var mutation = (Consumer<ClientAsyncConfiguration.Builder>) argument;
    return ClientAsyncConfiguration.builder().applyMutation(mutation).build();
  }

  private static void await(CountDownLatch latch) {
    try {
      latch.await(10, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private static final class Recording implements CompletionObserver {
    final AtomicInteger closes = new AtomicInteger();
    final AtomicInteger completed = new AtomicInteger();
    final CountDownLatch completions = new CountDownLatch(2);

    @Override
    public void rejected() {}

    @Override
    public void completed(long nanos) {
      completed.incrementAndGet();
      completions.countDown();
    }

    @Override
    public void close() {
      closes.incrementAndGet();
    }
  }
}
