package com.wcc.platform.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for Google Drive integration.
 *
 * <p>The {@code credentialsJson} field holds the full JSON content of a Google service account key.
 * In production (Fly.io), set the {@code GOOGLE_DRIVE_CREDENTIALS_JSON} environment variable to
 * this JSON content — no file needs to be bundled into the Docker image.
 *
 * @param credentialsJson full JSON content of the Google service account key, mapped from the
 *     {@code GOOGLE_DRIVE_CREDENTIALS_JSON} environment variable
 * @param connectTimeoutMs HTTP connect timeout in milliseconds; defaults to 60 seconds
 * @param readTimeoutMs HTTP read timeout in milliseconds; defaults to 90 seconds
 */
@ConfigurationProperties(prefix = "storage.google-drive")
public record GoogleDriveConfig(String credentialsJson, int connectTimeoutMs, int readTimeoutMs) {

  /** Default HTTP connect timeout in milliseconds. */
  private static final int CONNECT_MS = 60_000;

  /** Default HTTP read timeout in milliseconds. */
  private static final int READ_MS = 90_000;

  /** Applies default timeouts when they are not configured. */
  public GoogleDriveConfig {
    if (connectTimeoutMs <= 0) {
      connectTimeoutMs = CONNECT_MS;
    }
    if (readTimeoutMs <= 0) {
      readTimeoutMs = READ_MS;
    }
  }
}
