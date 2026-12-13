package com.wcc.platform.configuration;

import java.io.EOFException;
import java.util.Locale;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Classifies multipart upload failures by walking the exception cause chain. */
public final class MultipartErrorClassifier {

  private static final String CLIENT_ABORT = "ClientAbortException";

  private MultipartErrorClassifier() {}

  /**
   * Checks whether the upload failed because it exceeded the configured size limit.
   *
   * @param ex the multipart exception
   * @return true when any cause reports a size limit
   */
  public static boolean isUploadSizeExceeded(final Exception ex) {
    if (ex instanceof MaxUploadSizeExceededException) {
      return true;
    }
    for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
      final String name = cause.getClass().getSimpleName();
      final String message =
          cause.getMessage() == null ? "" : cause.getMessage().toLowerCase(Locale.ROOT);
      if (name.contains("SizeLimitExceeded")
          || name.contains("SizeException")
          || message.contains("size limit")
          || message.contains("exceeds the configured maximum")
          || message.contains("maximum upload size")) {
        return true;
      }
    }
    return false;
  }

  /**
   * Checks whether the client closed the connection before the body was fully received.
   *
   * @param ex the multipart exception
   * @return true when any cause is an end-of-stream or client abort
   */
  public static boolean isClientAbort(final Exception ex) {
    for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
      if (cause instanceof EOFException || CLIENT_ABORT.equals(cause.getClass().getSimpleName())) {
        return true;
      }
    }
    return false;
  }
}
