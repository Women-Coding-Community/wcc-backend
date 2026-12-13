package com.wcc.platform.repository.googledrive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.api.client.googleapis.json.GoogleJsonError;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpHeaders;
import com.google.api.client.http.HttpResponseException;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.Permission;
import com.wcc.platform.configuration.GoogleDriveConfig;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.platform.filestorage.FileStorageItem;
import com.wcc.platform.domain.platform.filestorage.FileStoragePage;
import com.wcc.platform.properties.FolderStorageProperties;
import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
class GoogleDriveFileStorageRepositoryTest {

  private static final String FOLDER_ID_ROOT = "test-folder-id";
  private final Drive driveServiceMock = mock(Drive.class);
  private final Drive.Files filesMock = mock(Drive.Files.class);
  private final Drive.Files.Create fileCreateMock = mock(Drive.Files.Create.class);
  private final Drive.Permissions permissionsMock = mock(Drive.Permissions.class);
  private final Drive.Permissions.Create permissionCreateMock =
      mock(Drive.Permissions.Create.class);

  private FolderStorageProperties properties;
  private GoogleDriveFileStorageRepository service;

  @BeforeEach
  void setUp() {
    properties = new FolderStorageProperties();
    properties.setMainFolder(FOLDER_ID_ROOT);

    service = new GoogleDriveFileStorageRepository(driveServiceMock, properties);
  }

  @Test
  @DisplayName(
      "Given blank credentials JSON, when constructing repository, then throw IllegalStateException")
  void shouldThrowIllegalStateExceptionWhenCredentialsJsonIsBlank() {
    var config = new GoogleDriveConfig("", 0, 0);

    assertThatThrownBy(
            () -> new GoogleDriveFileStorageRepository(new FolderStorageProperties(), config))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("GOOGLE_DRIVE_CREDENTIALS_JSON");
  }

  @Test
  @DisplayName(
      "Given valid file bytes and metadata, when uploading file, then return FileDetails and create public permission")
  void shouldUploadFileSuccessfully() throws Exception {
    File expectedFile = new File();
    expectedFile.setId("test-file-id");
    expectedFile.setName("test-file");
    expectedFile.setWebViewLink("http://google-drive-link");

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.create(any(File.class), any())).thenReturn(fileCreateMock);
    when(fileCreateMock.setSupportsAllDrives(true)).thenReturn(fileCreateMock);
    when(fileCreateMock.setFields("id, name, webViewLink")).thenReturn(fileCreateMock);
    when(fileCreateMock.execute()).thenReturn(expectedFile);

    when(driveServiceMock.permissions()).thenReturn(permissionsMock);
    when(permissionsMock.create(eq(expectedFile.getId()), any(Permission.class)))
        .thenReturn(permissionCreateMock);
    when(permissionCreateMock.setSupportsAllDrives(true)).thenReturn(permissionCreateMock);
    when(permissionCreateMock.execute()).thenReturn(new Permission());

    var actualFile =
        service.uploadFile("test-file", "text/plain", "Hello world".getBytes(), FOLDER_ID_ROOT);

    assertThat(actualFile).isNotNull();
    assertThat(actualFile.id()).isEqualTo(expectedFile.getId());
    assertThat(actualFile.webLink()).isEqualTo(expectedFile.getWebViewLink());

    verify(permissionsMock).create(eq(expectedFile.getId()), any(Permission.class));
    verify(fileCreateMock).execute();
  }

  @Test
  @DisplayName(
      "Given valid MultipartFile, when uploading file, then return FileDetails and create public permission")
  void shouldUploadMultipartFileSuccessfully() throws Exception {
    File expectedFile = new File();
    expectedFile.setId("test-file-id");
    expectedFile.setName("test-file");
    expectedFile.setWebViewLink("http://google-drive-link");

    MultipartFile multipartFile = mock(MultipartFile.class);

    when(multipartFile.getOriginalFilename()).thenReturn("test-file");
    when(multipartFile.getContentType()).thenReturn("text/plain");
    when(multipartFile.getBytes()).thenReturn("Hello world".getBytes());

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.create(any(File.class), any())).thenReturn(fileCreateMock);
    when(fileCreateMock.setSupportsAllDrives(true)).thenReturn(fileCreateMock);
    when(fileCreateMock.setFields("id, name, webViewLink")).thenReturn(fileCreateMock);
    when(fileCreateMock.execute()).thenReturn(expectedFile);

    when(driveServiceMock.permissions()).thenReturn(permissionsMock);
    when(permissionsMock.create(eq(expectedFile.getId()), any(Permission.class)))
        .thenReturn(permissionCreateMock);
    when(permissionCreateMock.setSupportsAllDrives(true)).thenReturn(permissionCreateMock);
    when(permissionCreateMock.execute()).thenReturn(new Permission());

    var googleDriveService = new GoogleDriveFileStorageRepository(driveServiceMock, properties);

    var actualFile = googleDriveService.uploadFile(multipartFile, FOLDER_ID_ROOT);

    assertThat(actualFile).isNotNull();
    assertThat(actualFile.id()).isEqualTo(expectedFile.getId());
    assertThat(actualFile.webLink()).isEqualTo(expectedFile.getWebViewLink());

    verify(permissionsMock).create(eq(expectedFile.getId()), any(Permission.class));
    verify(fileCreateMock).execute();
  }

  @Test
  @DisplayName(
      "Given upload failure from Google Drive API, when uploading file, then throw PlatformInternalException")
  void shouldThrowPlatformInternalExceptionWhenUploadFails() throws Exception {
    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.create(any(File.class), any())).thenReturn(fileCreateMock);
    when(fileCreateMock.setSupportsAllDrives(true)).thenReturn(fileCreateMock);
    when(fileCreateMock.setFields("id, name, webViewLink")).thenReturn(fileCreateMock);
    when(fileCreateMock.execute()).thenThrow(new IOException("Test exception"));

    assertThatThrownBy(
            () -> service.uploadFile("test-file", "text/plain", new byte[] {}, FOLDER_ID_ROOT))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to upload file");

    verify(fileCreateMock).execute();
  }

  @Test
  @DisplayName(
      "Given valid file ID, when deleting file, then execute delete with supportsAllDrives enabled")
  void shouldDeleteFileSuccessfully() throws Exception {
    Drive.Files.Delete fileDeleteMock = mock(Drive.Files.Delete.class);

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.delete("test-file-id")).thenReturn(fileDeleteMock);
    when(fileDeleteMock.setSupportsAllDrives(true)).thenReturn(fileDeleteMock);

    service.deleteFile("test-file-id");

    verify(fileDeleteMock).execute();
  }

  @Test
  @DisplayName(
      "Given drive API error on deletion, when deleting file, then throw PlatformInternalException")
  void shouldThrowPlatformInternalExceptionWhenDeleteFails() throws Exception {
    Drive.Files.Delete fileDeleteMock = mock(Drive.Files.Delete.class);
    var forbiddenException = googleJsonResponseException(403);

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.delete("invalid-file-id")).thenReturn(fileDeleteMock);
    when(fileDeleteMock.setSupportsAllDrives(true)).thenReturn(fileDeleteMock);
    doThrow(forbiddenException).when(fileDeleteMock).execute();

    assertThatThrownBy(() -> service.deleteFile("invalid-file-id"))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to delete file")
        .hasCause(forbiddenException);

    verify(fileDeleteMock).execute();
  }

  @Test
  @DisplayName(
      "Given Drive returns 404, when deleting file, "
          + "then throw PlatformInternalException because absence cannot be verified")
  void shouldThrowPlatformInternalExceptionWhenDeleteReturnsNotFound() throws Exception {
    Drive.Files.Delete fileDeleteMock = mock(Drive.Files.Delete.class);
    var notFoundException = googleJsonResponseException(404);

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.delete("not-found-file-id")).thenReturn(fileDeleteMock);
    when(fileDeleteMock.setSupportsAllDrives(true)).thenReturn(fileDeleteMock);
    doThrow(notFoundException).when(fileDeleteMock).execute();

    assertThatThrownBy(() -> service.deleteFile("not-found-file-id"))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to delete file")
        .hasCause(notFoundException);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"/app/data/folder-id/member_picture.jpeg", "data/images/photo.png"})
  @DisplayName(
      "Given a file ID that cannot be a Drive ID, when deleting file, "
          + "then skip the Drive call because no Drive file can exist for it")
  void shouldSkipDriveDeleteForNonDriveFileId(final String fileId) {
    service.deleteFile(fileId);

    verifyNoInteractions(driveServiceMock);
  }

  private GoogleJsonResponseException googleJsonResponseException(final int statusCode) {
    var details = new GoogleJsonError();
    details.setMessage("File operation failed");
    return new GoogleJsonResponseException(
        new HttpResponseException.Builder(statusCode, "Error", new HttpHeaders()),
        details);
  }

  @Test
  @DisplayName("Given valid file ID, when getting file, then return File metadata")
  void shouldGetFileSuccessfully() throws Exception {
    Drive.Files.Get fileGetMock = mock(Drive.Files.Get.class);
    File expectedFile = new File();
    expectedFile.setId("test-file-id");
    expectedFile.setName("test-file");
    expectedFile.setWebViewLink("http://google-drive-link");

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.get("test-file-id")).thenReturn(fileGetMock);
    when(fileGetMock.setSupportsAllDrives(true)).thenReturn(fileGetMock);
    when(fileGetMock.setFields("id, name, webViewLink")).thenReturn(fileGetMock);
    when(fileGetMock.execute()).thenReturn(expectedFile);

    FileStorageItem actualFile = service.getFile("test-file-id");

    assertThat(actualFile).isNotNull();
    assertThat(actualFile.id()).isEqualTo(expectedFile.getId());
    assertThat(actualFile.name()).isEqualTo(expectedFile.getName());
    assertThat(actualFile.webViewLink()).isEqualTo(expectedFile.getWebViewLink());
    verify(fileGetMock).execute();
  }

  @Test
  @DisplayName(
      "Given drive API error on get, when getting file, then throw PlatformInternalException")
  void shouldThrowPlatformInternalExceptionWhenGetFails() throws Exception {
    Drive.Files.Get fileGetMock = mock(Drive.Files.Get.class);

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.get("invalid-file-id")).thenReturn(fileGetMock);
    when(fileGetMock.setSupportsAllDrives(true)).thenReturn(fileGetMock);
    when(fileGetMock.setFields("id, name, webViewLink")).thenReturn(fileGetMock);
    when(fileGetMock.execute()).thenThrow(new IOException("Test exception"));

    assertThatThrownBy(() -> service.getFile("invalid-file-id"))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to get file");

    verify(fileGetMock).execute();
  }

  @Test
  @DisplayName("Given valid page size, when listing files, then return FileStoragePage")
  void shouldListFilesSuccessfully() throws Exception {
    Drive.Files.List fileListMock = mock(Drive.Files.List.class);
    com.google.api.services.drive.model.FileList expectedFileList =
        new com.google.api.services.drive.model.FileList();
    expectedFileList.setFiles(Collections.emptyList());

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.list()).thenReturn(fileListMock);
    when(fileListMock.setSupportsAllDrives(true)).thenReturn(fileListMock);
    when(fileListMock.setIncludeItemsFromAllDrives(true)).thenReturn(fileListMock);
    when(fileListMock.setPageSize(10)).thenReturn(fileListMock);
    when(fileListMock.setFields("nextPageToken, files(id, name, webViewLink)"))
        .thenReturn(fileListMock);
    when(fileListMock.execute()).thenReturn(expectedFileList);

    FileStoragePage actualFileList = service.listFiles(10);

    assertThat(actualFileList).isNotNull();
    verify(fileListMock).execute();
  }

  @Test
  @DisplayName(
      "Given drive API error on list, when listing files, then throw PlatformInternalException")
  void shouldThrowPlatformInternalExceptionWhenListFails() throws Exception {
    Drive.Files.List fileList = mock(Drive.Files.List.class);

    when(driveServiceMock.files()).thenReturn(filesMock);
    when(filesMock.list()).thenReturn(fileList);
    when(fileList.setSupportsAllDrives(true)).thenReturn(fileList);
    when(fileList.setIncludeItemsFromAllDrives(true)).thenReturn(fileList);
    when(fileList.setPageSize(10)).thenReturn(fileList);
    when(fileList.setFields("nextPageToken, files(id, name, webViewLink)")).thenReturn(fileList);
    when(fileList.execute()).thenThrow(new IOException("Test exception"));

    assertThatThrownBy(() -> service.listFiles(10))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to list files");

    verify(fileList).execute();
  }
}
