package com.wcc.platform.domain.resource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts Google Drive file links into URLs suitable for embedding as images in a browser. */
public final class GoogleDriveImageUrl {

  private static final String THUMBNAIL_URL = "https://drive.google.com/thumbnail?id=%s&sz=w400";
  private static final Pattern DRIVE_FILE_PATH =
      Pattern.compile("^/file/d/([A-Za-z0-9_-]+)(?:/.*)?$");
  private static final Pattern DRIVE_FILE_ID = Pattern.compile("[A-Za-z0-9_-]+");

  private GoogleDriveImageUrl() {}

  /**
   * Converts supported Google Drive file links to the browser-loadable thumbnail endpoint.
   *
   * @param imageUrl the original image URL
   * @return the Google Drive thumbnail URL, or the original URL when it is not a supported Drive
   *     file link
   */
  public static String toBrowserLoadableUrl(final String imageUrl) {
    if (imageUrl == null || imageUrl.isBlank()) {
      return imageUrl;
    }

    try {
      final URI uri = URI.create(imageUrl);
      if (!isDriveHttpUrl(uri)) {
        return imageUrl;
      }

      final String fileId = extractFileId(uri);
      return fileId == null ? imageUrl : THUMBNAIL_URL.formatted(fileId);
    } catch (IllegalArgumentException e) {
      return imageUrl;
    }
  }

  private static boolean isDriveHttpUrl(final URI uri) {
    return ("http".equalsIgnoreCase(uri.getScheme())
            || "https".equalsIgnoreCase(uri.getScheme()))
        && "drive.google.com".equalsIgnoreCase(uri.getHost());
  }

  private static String extractFileId(final URI uri) {
    final Matcher pathMatcher = DRIVE_FILE_PATH.matcher(uri.getPath());
    if (pathMatcher.matches()) {
      return pathMatcher.group(1);
    }

    if (uri.getRawQuery() == null) {
      return null;
    }

    for (final String parameter : uri.getRawQuery().split("&")) {
      final String[] keyAndValue = parameter.split("=", 2);
      if (keyAndValue.length == 2 && "id".equals(keyAndValue[0])) {
        final String fileId = URLDecoder.decode(keyAndValue[1], StandardCharsets.UTF_8);
        return DRIVE_FILE_ID.matcher(fileId).matches() ? fileId : null;
      }
    }

    return null;
  }
}
