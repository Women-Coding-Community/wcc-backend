package com.wcc.platform.domain.resource;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GoogleDriveImageUrlTest {

  @Test
  @DisplayName(
      "Given a Google Drive web view link, when converting it for an image, then use thumbnail URL")
  void shouldConvertDriveWebViewLinkToThumbnailUrl() {
    final String result =
        GoogleDriveImageUrl.toBrowserLoadableUrl(
            "https://drive.google.com/file/d/file-id_123/view?usp=sharing");

    assertThat(result).isEqualTo("https://drive.google.com/thumbnail?id=file-id_123&sz=w400");
  }

  @Test
  @DisplayName(
      "Given a Google Drive download link, when converting it for an image, then use thumbnail URL")
  void shouldConvertDriveDownloadLinkToThumbnailUrl() {
    final String result =
        GoogleDriveImageUrl.toBrowserLoadableUrl(
            "https://drive.google.com/uc?id=file-id-456&export=download");

    assertThat(result).isEqualTo("https://drive.google.com/thumbnail?id=file-id-456&sz=w400");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://example.com/profile.jpg",
        "https://drive.google.com/drive/my-drive",
        "https://drive.google.com/uc?id=bad/id&export=download"
      })
  @DisplayName(
      "Given an unsupported image URL, when converting it, "
          + "then preserve the original URL")
  void shouldPreserveUnsupportedImageUrls(final String imageUrl) {
    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(imageUrl)).isEqualTo(imageUrl);
  }

  @Test
  @DisplayName(
      "Given a null, blank, or malformed URL, when converting it, "
          + "then return it unchanged")
  void shouldPreserveNullBlankAndMalformedUrls() {
    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(null)).isNull();
    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl("   ")).isEqualTo("   ");

    final String malformedUrl = "not a valid uri";
    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(malformedUrl)).isEqualTo(malformedUrl);
  }

  @Test
  @DisplayName(
      "Given an existing thumbnail URL, when converting it again, "
          + "then preserve the URL")
  void shouldPreserveAlreadyConvertedThumbnailUrl() {
    final String thumbnailUrl =
        "https://drive.google.com/thumbnail?id=existing-file-id&sz=w400";

    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(thumbnailUrl)).isEqualTo(thumbnailUrl);
  }
}
