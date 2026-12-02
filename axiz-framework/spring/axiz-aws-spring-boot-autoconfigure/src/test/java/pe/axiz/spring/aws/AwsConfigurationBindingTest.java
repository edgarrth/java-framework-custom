package pe.axiz.spring.aws;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import pe.axiz.adapter.aws.transport.AwsClientSettings;

class AwsConfigurationBindingTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(AxizAwsIdentityAutoConfiguration.class));

  @Test
  void regionPrecedencePreservesBothLiteralAndOsEnvironmentSources() {
    for (boolean os : new boolean[] {false, true}) {
      runner
          .withInitializer(
              context ->
                  context
                      .getEnvironment()
                      .getPropertySources()
                      .addFirst(
                          os
                              ? new SystemEnvironmentPropertySource(
                                  "fixture", Map.of("AWS_REGION", "us-west-2"))
                              : new MapPropertySource(
                                  "fixture", Map.of("AWS_REGION", "us-west-2"))))
          .run(
              context -> {
                assertThat(context).hasNotFailed();
                var settings = context.getBean(AwsClientConfiguration.class);
                assertThat(
                        AwsClientSettings.resolveRegion(
                                settings, AwsClientSettings.RegionPolicy.EXPLICIT)
                            .id())
                    .isEqualTo("us-west-2");
              });
    }
    runner
        .withPropertyValues(
            "AWS_REGION=us-west-2", "aws.region=eu-west-1", "axiz.aws.region=ap-south-1")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var settings = context.getBean(AwsClientConfiguration.class);
              assertThat(
                      AwsClientSettings.resolveRegion(
                              settings, AwsClientSettings.RegionPolicy.EXPLICIT)
                          .id())
                  .isEqualTo("ap-south-1");
              assertThat(settings.apply("aws.region")).isEqualTo("eu-west-1");
              assertThat(settings.apply("AWS_REGION")).isEqualTo("us-west-2");
              assertThat(settings.apply("unowned.secret")).isNull();
            });
    runner
        .withPropertyValues("AWS_REGION=us-west-2", "aws.region=", "axiz.aws.region= ")
        .run(
            context ->
                assertThat(
                        AwsClientSettings.resolveRegion(
                                context.getBean(AwsClientConfiguration.class),
                                AwsClientSettings.RegionPolicy.EXPLICIT)
                            .id())
                    .isEqualTo("us-west-2"));
  }

  @Test
  void endpointDefaultsAndOverridesDoNotExposeReferences() {
    runner.run(
        context -> {
          assertThat(context).hasNotFailed();
          var settings = context.getBean(AwsClientConfiguration.class);
          assertThat(settings.apply("axiz.aws.endpoint")).isNull();
          assertThat(settings.apply("axiz.aws.s3.endpoint")).isNull();
        });
    runner
        .withPropertyValues(
            "axiz.aws.endpoint=https://sensitive-host.test",
            "axiz.aws.s3.endpoint=https://s3-private.test")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var settings = context.getBean(AwsClientConfiguration.class);
              assertThat(settings.apply("axiz.aws.endpoint"))
                  .isEqualTo("https://sensitive-host.test");
              assertThat(settings.apply("axiz.aws.s3.endpoint"))
                  .isEqualTo("https://s3-private.test");
              assertThat(settings.toString()).doesNotContain("sensitive-host", "s3-private");
            });
  }
}
