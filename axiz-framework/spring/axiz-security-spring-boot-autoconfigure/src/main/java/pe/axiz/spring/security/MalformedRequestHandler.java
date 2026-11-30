package pe.axiz.spring.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;

/** Conserva el 400 del firewall sin redispatch a /error ni exponer el motivo interno. */
final class MalformedRequestHandler implements RequestRejectedHandler {
  private final SecurityProblems problems;

  MalformedRequestHandler(SecurityProblems problems) {
    this.problems = problems;
  }

  @Override
  public void handle(
      HttpServletRequest request, HttpServletResponse response, RequestRejectedException exception)
      throws IOException {
    if (response.isCommitted()) return;
    response.setHeader("Cache-Control", "no-store");
    ProblemAuthenticationEntryPoint.write(
        response,
        HttpServletResponse.SC_BAD_REQUEST,
        problems.badRequest(LocaleContextHolder.getLocale()));
  }
}
