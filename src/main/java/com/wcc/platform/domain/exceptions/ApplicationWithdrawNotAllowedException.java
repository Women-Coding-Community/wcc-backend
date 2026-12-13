package com.wcc.platform.domain.exceptions;

/**
 * Thrown when a mentee tries to withdraw an application that is no longer awaiting mentor action,
 * for example a matched or rejected application. Mapped to HTTP 409 Conflict by the global
 * exception handler.
 */
public class ApplicationWithdrawNotAllowedException extends ApplicationMenteeWorkflowException {

  /**
   * Create exception with the given message.
   *
   * @param message description of why the application cannot be withdrawn
   */
  public ApplicationWithdrawNotAllowedException(final String message) {
    super(message);
  }
}
