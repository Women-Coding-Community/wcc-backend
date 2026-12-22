package com.wcc.platform.domain.resource;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

  @Test
  @DisplayName(
      "Given a non-Google Drive image URL, when converting it for an image, then preserve the URL")
  void shouldPreserveNonGoogleDriveImageUrl() {
    final String imageUrl = "https://example.com/profile.jpg";

    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(imageUrl)).isEqualTo(imageUrl);
  }

  @Test
  @DisplayName(
      "Given a Google Drive URL without a file ID, when converting it for an image, then preserve the URL")
  void shouldPreserveDriveUrlWithoutFileId() {
    final String imageUrl = "https://drive.google.com/drive/my-drive";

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
      "Given a Drive URL with an invalid file ID, when converting it, "
          + "then preserve the URL")
  void shouldPreserveDriveUrlWithInvalidFileIdQueryParam() {
    final String imageUrl = "https://drive.google.com/uc?id=bad/id&export=download";

    assertThat(GoogleDriveImageUrl.toBrowserLoadableUrl(imageUrl)).isEqualTo(imageUrl);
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
