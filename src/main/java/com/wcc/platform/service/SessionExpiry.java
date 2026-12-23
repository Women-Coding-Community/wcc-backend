package com.wcc.platform.service;

import com.wcc.platform.domain.exceptions.UnauthorizedException;
import jakarta.servlet.ServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Reports a request whose bearer token belongs to an expired session. The token filter marks the
 * request; the code that needs an authenticated user turns the mark into a 401 with a
 * session-expired message.
 */
public final class SessionExpiry {

  /** Request attribute set by the token filter when the bearer token has expired. */
  public static final String ATTRIBUTE = "auth.sessionExpired";

  private static final String MESSAGE = "Session expired. Please log in again.";

  private SessionExpiry() {}

  /**
   * Throws when the current request was presented with an expired bearer token.
   *
   * @throws UnauthorizedException if the request's bearer token has expired
   */
  public static void throwIfExpiredRequest() {
    final RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
    if (attributes instanceof ServletRequestAttributes servletAttrs) {
      final ServletRequest request = servletAttrs.getRequest();
      if (Boolean.TRUE.equals(request.getAttribute(ATTRIBUTE))) {
        throw new UnauthorizedException(MESSAGE);
      }
    }
  }
}
