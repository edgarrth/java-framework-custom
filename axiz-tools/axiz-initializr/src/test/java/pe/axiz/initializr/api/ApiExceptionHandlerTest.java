package pe.axiz.initializr.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApiExceptionHandlerTest {
  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(
      pe.axiz.initializr.service.PublicationException.Phase.class)
  void partialPublicationErrorsExposeOnlyStableRecoveryFields(
      pe.axiz.initializr.service.PublicationException.Phase phase) {
    var operation = java.util.UUID.randomUUID();
    var failure = org.mockito.Mockito.mock(pe.axiz.initializr.service.PublicationException.class);
    org.mockito.Mockito.when(failure.phase()).thenReturn(phase);
    org.mockito.Mockito.when(failure.operation()).thenReturn(operation);
    org.mockito.Mockito.when(failure.repository()).thenReturn("ana/orders");
    org.mockito.Mockito.when(failure.getMessage())
        .thenReturn("sensitive-provider-token\r\nforged-log");
    var problem = new ApiExceptionHandler().publicationIncomplete(failure);
    assertThat(problem.getStatus())
        .isEqualTo(
            phase == pe.axiz.initializr.service.PublicationException.Phase.CONFLICT ? 409 : 503);
    assertThat(problem.getTitle()).isEqualTo("Publication incomplete");
    assertThat(problem.getDetail())
        .contains(
            phase == pe.axiz.initializr.service.PublicationException.Phase.CONFLICT
                ? "automatic publication stopped"
                : "retry with the same operation");
    assertThat(problem.getProperties())
        .containsEntry("operationId", operation.toString())
        .containsEntry("phase", phase.name())
        .containsEntry("repository", "ana/orders");
    assertThat(problem.toString()).doesNotContain("sensitive-provider-token", "forged-log");
  }

  @Test
  void invalidProjectRetainsActionableProblemFieldsAndLintFindings() {
    var finding =
        new pe.axiz.codegen.openapi.LintFinding(
            "contract-1", "error", "$.paths", "Missing contract operation");
    var problem =
        new ApiExceptionHandler()
            .invalid(
                new pe.axiz.codegen.GenerationException(
                    java.util.List.of("Invalid project name"), java.util.List.of(finding)));
    assertThat(problem.getStatus()).isEqualTo(422);
    assertThat(problem.getType())
        .isEqualTo(java.net.URI.create("https://axiz.dev/problems/invalid-project"));
    assertThat(problem.getTitle()).isEqualTo("Invalid project request");
    assertThat(problem.getProperties())
        .containsEntry("problems", java.util.List.of("Invalid project name"))
        .containsEntry(
            "findings",
            java.util.List.of(
                java.util.Map.of(
                    "rule",
                    "contract-1",
                    "severity",
                    "error",
                    "location",
                    "$.paths",
                    "message",
                    "Missing contract operation")));
    var auth =
        new ApiExceptionHandler()
            .authorizationRequired(
                new org.springframework.security.oauth2.client.ClientAuthorizationRequiredException(
                    "github"));
    assertThat(auth.getStatus()).isEqualTo(403);
    assertThat(auth.getTitle()).isEqualTo("Authorization required");
    assertThat(auth.getProperties())
        .containsEntry("registration", "github")
        .containsEntry("authorize", "/oauth2/authorization/github");
  }

  @Test
  void internalArgumentMessagesNeverBecomePublicDetails() {
    var problem =
        new ApiExceptionHandler()
            .badRequest(
                new IllegalArgumentException("CANARY credential=private-value path=/secrets/key"));
    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.toString()).doesNotContain("CANARY", "private-value", "/secrets/");
    assertThat(problem.getDetail()).isEqualTo("Invalid request parameters");
  }
}
