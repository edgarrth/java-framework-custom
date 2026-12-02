package pe.axiz.quality.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** Compara lecturas escalares anteriores con sus contratos tipados, incluidos vacío y ausencia. */
class ConfigurationMigrationEquivalenceTest {
  record Migration(
      String key,
      String owner,
      String prefix,
      String accessor,
      Class<?> scalar,
      Object previousDefault,
      List<String> values) {}

  private static Migration text(
      String key, String owner, String prefix, String accessor, String fallback) {
    return new Migration(
        key, owner, prefix, accessor, String.class, fallback, List.of("", "custom", " value "));
  }

  private static Migration flag(
      String key, String owner, String prefix, String accessor, boolean fallback) {
    return new Migration(
        key,
        owner,
        prefix,
        accessor,
        Boolean.class,
        fallback,
        List.of("", "true", "false", "TRUE", "on", "off"));
  }

  private static Stream<Migration> migrations() {
    return Stream.of(
        text(
            "axiz.inbox.table",
            "pe.axiz.spring.inbox.properties.AxizInboxStoreProperties",
            "axiz.inbox",
            "table",
            "axiz_inbox"),
        text(
            "axiz.outbox.table",
            "pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties",
            "axiz.outbox",
            "table",
            "axiz_outbox"),
        text(
            "axiz.outbox.audit-chain-table",
            "pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties",
            "axiz.outbox",
            "auditChainTable",
            "axiz_audit_chain"),
        text(
            "axiz.sequence.table",
            "pe.axiz.spring.sequence.AxizSequenceStoreProperties",
            "axiz.sequence",
            "table",
            "axiz_sequence"),
        text(
            "axiz.scheduling.table",
            "pe.axiz.spring.scheduling.AxizSchedulingStoreProperties",
            "axiz.scheduling",
            "table",
            "shedlock"),
        new Migration(
            "axiz.outbox.audit-statement-timeout",
            "pe.axiz.spring.outbox.properties.AxizOutboxStoreProperties",
            "axiz.outbox",
            "auditStatementTimeout",
            Duration.class,
            Duration.ofSeconds(2),
            List.of("", "PT5S", "250ms", "1m")),
        new Migration(
            "axiz.messaging.aws.api-call-timeout",
            "pe.axiz.spring.messaging.properties.AxizMessagingAwsClientProperties",
            "axiz.messaging.aws",
            "apiCallTimeout",
            Duration.class,
            Duration.ofSeconds(10),
            List.of("", "PT5S", "250ms", "1m")),
        flag(
            "axiz.i18n.enabled",
            "pe.axiz.spring.i18n.AxizI18nProperties",
            "axiz.i18n",
            "enabled",
            true),
        flag(
            "axiz.resilience.methods.enabled",
            "pe.axiz.spring.resilience.AxizResilienceProperties",
            "axiz.resilience",
            "methods.enabled",
            true),
        text(
            "axiz.config.environment",
            "pe.axiz.spring.config.properties.AxizConfigProperties",
            "axiz.config",
            "environment",
            null),
        flag(
            "axiz.config.enabled",
            "pe.axiz.spring.config.properties.AxizConfigProperties",
            "axiz.config",
            "enabled",
            true),
        text(
            "spring.application.name",
            "pe.axiz.spring.config.properties.ApplicationIdentityProperties",
            "spring.application",
            "nameOrApplication",
            "application"),
        text(
            "axiz.notification.destination",
            "pe.axiz.spring.notification.AxizNotificationProperties",
            "axiz.notification",
            "destination",
            "notifications"),
        text(
            "axiz.dynamodb.table-prefix",
            "pe.axiz.spring.dynamodb.AxizDynamoDbProperties",
            "axiz.dynamodb",
            "tablePrefix",
            ""),
        text(
            "axiz.tenancy.header",
            "pe.axiz.spring.tenancy.properties.AxizTenancyProperties",
            "axiz.tenancy",
            "header",
            "X-Tenant-Id"),
        flag(
            "axiz.tenancy.enabled",
            "pe.axiz.spring.tenancy.properties.AxizTenancyProperties",
            "axiz.tenancy",
            "enabled",
            false),
        flag(
            "axiz.secrets.enabled",
            "pe.axiz.spring.secrets.AxizSecretsProperties",
            "axiz.secrets",
            "enabled",
            true),
        flag(
            "axiz.r2dbc.flyway-from-r2dbc",
            "pe.axiz.spring.r2dbc.AxizR2dbcProperties",
            "axiz.r2dbc",
            "flywayFromR2dbc",
            true),
        text(
            "management.endpoints.web.base-path",
            "pe.axiz.spring.security.ManagementWebProperties",
            "management.endpoints.web",
            "basePath",
            "/actuator"),
        text(
            "axiz.aws.region",
            "pe.axiz.spring.aws.AxizAwsClientProperties",
            "axiz.aws",
            "region",
            null),
        text("aws.region", "pe.axiz.spring.aws.AwsRegionProperties", "aws", "region", null),
        flag(
            "axiz.r2dbc.iam.enabled",
            "pe.axiz.spring.r2dbc.aws.AxizR2dbcAwsProperties",
            "axiz.r2dbc.iam",
            "enabled",
            false),
        flag(
            "axiz.outbox.relay.enabled",
            "pe.axiz.spring.outbox.properties.AxizOutboxProperties",
            "axiz.outbox",
            "relay.enabled",
            true),
        flag(
            "axiz.messaging.consumer.transactional",
            "pe.axiz.spring.messaging.properties.AxizMessagingProperties",
            "axiz.messaging",
            "consumer.transactional",
            true),
        new Migration(
            "axiz.messaging.consumer.handler-timeout",
            "pe.axiz.spring.messaging.properties.AxizMessagingProperties",
            "axiz.messaging",
            "consumer.handlerTimeout",
            Duration.class,
            Duration.ofSeconds(30),
            List.of("", "PT5S", "250ms", "1m")),
        new Migration(
            "axiz.bff.timeout",
            "pe.axiz.structure.bff.spring.AxizBffProperties",
            "axiz.bff",
            "timeout",
            Duration.class,
            Duration.ofSeconds(3),
            List.of("", "PT5S", "250ms", "1m")),
        new Migration(
            "axiz.messaging.kafka.send-workers",
            "pe.axiz.spring.messaging.kafka.AxizMessagingKafkaProperties",
            "axiz.messaging.kafka",
            "sendWorkers",
            Integer.class,
            2,
            List.of("", "1", "3", "64")),
        new Migration(
            "axiz.messaging.kafka.send-queue-capacity",
            "pe.axiz.spring.messaging.kafka.AxizMessagingKafkaProperties",
            "axiz.messaging.kafka",
            "sendQueueCapacity",
            Integer.class,
            256,
            List.of("", "0", "128", "65536")));
  }

  @TestFactory
  Stream<DynamicTest> preservesPreviousScalarSemantics() {
    return migrations()
        .flatMap(
            migration ->
                Stream.concat(Stream.of((String) null), migration.values().stream())
                    .map(
                        raw ->
                            DynamicTest.dynamicTest(
                                migration.key()
                                    + " / "
                                    + (raw == null ? "absent" : raw.isEmpty() ? "empty" : raw),
                                () -> compare(migration, raw))));
  }

  private static void compare(Migration migration, String raw) throws Exception {
    var environment = new StandardEnvironment();
    environment
        .getPropertySources()
        .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    environment
        .getPropertySources()
        .remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    if (raw != null)
      environment
          .getPropertySources()
          .addFirst(new MapPropertySource("migration", Map.of(migration.key(), raw)));
    var binder = Binder.get(environment);
    // Estas cinco claves ya estaban enlazadas a boolean en records antes de C-08;
    // el arranque anterior rechazaba vacío aunque una lectura escalar aislada devolviera default.
    if ("".equals(raw)
        && Set.of(
                "axiz.tenancy.enabled",
                "axiz.r2dbc.flyway-from-r2dbc",
                "axiz.r2dbc.iam.enabled",
                "axiz.outbox.relay.enabled",
                "axiz.messaging.consumer.transactional")
            .contains(migration.key())) {
      assertThrows(
          BindException.class,
          () ->
              binder.bindOrCreate(
                  migration.prefix(), Bindable.of(Class.forName(migration.owner()))));
      return;
    }
    Object old;
    if (migration.scalar() == Duration.class) {
      old =
          binder
              .bind(migration.key(), Duration.class)
              .orElse((Duration) migration.previousDefault());
    } else {
      old = environment.getProperty(migration.key(), migration.scalar());
      if (old == null) old = migration.previousDefault();
    }
    Object actual =
        binder.bindOrCreate(migration.prefix(), Bindable.of(Class.forName(migration.owner())));
    for (String method : migration.accessor().split("\\.")) {
      var accessor = actual.getClass().getMethod(method);
      accessor.setAccessible(true);
      actual = accessor.invoke(actual);
    }
    assertEquals(old, actual, migration.key());
  }
}
