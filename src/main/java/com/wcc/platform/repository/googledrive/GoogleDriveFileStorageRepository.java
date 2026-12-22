package com.wcc.platform.repository.googledrive;

import static com.google.api.client.http.HttpStatusCodes.STATUS_CODE_NOT_FOUND;

import com.google.api.client.http.InputStreamContent;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.Permission;
import com.wcc.platform.configuration.GoogleDriveConfig;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.platform.filestorage.FileStorageItem;
import com.wcc.platform.domain.platform.filestorage.FileStoragePage;
import com.wcc.platform.domain.platform.filestorage.FileStored;
import com.wcc.platform.properties.FolderStorageProperties;
import com.wcc.platform.repository.FileStorageRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Service for interacting with Google Drive API. */
@Slf4j
@Service
@ConditionalOnProperty(
    prefix = "storage",
    name = "type",
    havingValue = "google",
    matchIfMissing = true)
public class GoogleDriveFileStorageRepository implements FileStorageRepository {

  /**
   * Characters a Drive file ID can contain. IDs stored by other storage types, such as absolute
   * paths from local storage, never match.
   */
  private static final Pattern DRIVE_FILE_ID = Pattern.compile("[A-Za-z0-9_-]+");

  private final Drive driveService;
  private final FolderStorageProperties folders;

  /** Constructor with dependencies. */
  public GoogleDriveFileStorageRepository(
      final Drive driveService, final FolderStorageProperties folders) {
    this.driveService = driveService;
    this.folders = folders;
  }

  /** Spring constructor: builds the Drive client using service account credentials. */
  @Autowired
  public GoogleDriveFileStorageRepository(
      final FolderStorageProperties folders, final GoogleDriveConfig googleDriveConfig)
      throws GeneralSecurityException, IOException {
    this.driveService = GoogleDriveCredentialLoader.buildDriveService(googleDriveConfig);
    this.folders = folders;
  }

  @Override
  public FolderStorageProperties getFolders() {
    return folders;
  }

  /**
   * Uploads a file to Google Drive.
   *
   * @param fileName Name of the file
   * @param contentType MIME type of the file
   * @param fileData File data as byte array
   * @param folder folder-id from google drive.
   * @return Google Drive file information
   */
  @Override
  public FileStored uploadFile(
      final String fileName, final String contentType, final byte[] fileData, final String folder) {
    try {
      final var fileMetadata = new File();
      fileMetadata.setName(fileName);
      if (StringUtils.isBlank(folder)) {
        fileMetadata.setParents(Collections.singletonList(folders.getMainFolder()));
        log.warn("folder-id is blank; " + "uploading to My Drive root without specifying parents.");
      } else {
        fileMetadata.setParents(Collections.singletonList(folder));
      }

      final var mediaContent =
          new InputStreamContent(contentType, new ByteArrayInputStream(fileData));

      final var file =
          files()
              .create(fileMetadata, mediaContent)
              .setSupportsAllDrives(true)
              .setFields("id, name, webViewLink")
              .execute();

      final var permission = new Permission().setType("anyone").setRole("reader");

      permissions().create(file.getId(), permission).setSupportsAllDrives(true).execute();

      return new FileStored(file.getId(), file.getWebViewLink());
    } catch (IOException e) {
      throw new PlatformInternalException(
          "Failed to upload file", e);
    }
  }

  /** Uploads a file to a specific Google Drive folder. */
  @Override
  public FileStored uploadFile(final MultipartFile file, final String folderId) {
    try {
      return uploadFile(
          file.getOriginalFilename(), file.getContentType(), file.getBytes(), folderId);
    } catch (IOException e) {
      throw new PlatformInternalException(
          "Failed to upload file", e);
    }
  }

  /**
   * Deletes a file from Google Drive.
   *
   * <p>A 404 does not fail cleanup because Drive uses it for both missing files and files the
   * service account cannot access. An inaccessible file may remain in Drive, but its stale
   * reference will not block replacing or deleting the resource. IDs that cannot be Drive IDs,
   * such as legacy local storage paths, are skipped because no Drive file can exist for them.
   *
   * @param fileId the Drive file ID to delete
   * @throws PlatformInternalException if Drive rejects the request with an error other than 404
   *     or the request fails
   */
  @Override
  public void deleteFile(final String fileId) {
    if (StringUtils.isBlank(fileId) || !DRIVE_FILE_ID.matcher(fileId).matches()) {
      log.info("Skipping Drive delete for a file ID that is not a Drive ID");
      return;
    }
    try {
      files().delete(fileId).setSupportsAllDrives(true).execute();
    } catch (GoogleJsonResponseException e) {
      if (e.getStatusCode() == STATUS_CODE_NOT_FOUND) {
        log.warn(
            "Google Drive returned 404 while deleting a file; skipping cleanup because it may be"
                + " missing or inaccessible");
        return;
      }
      throw new PlatformInternalException("Failed to delete file", e);
    } catch (IOException e) {
      throw new PlatformInternalException("Failed to delete file", e);
    }
  }

  /** Gets a file from Google Drive. */
  public FileStorageItem getFile(final String fileId) {
    try {
      final var file =
          files()
              .get(fileId)
              .setSupportsAllDrives(true)
              .setFields("id, name, webViewLink")
              .execute();
      return new FileStorageItem(file.getId(), file.getName(), file.getWebViewLink());
    } catch (IOException e) {
      throw new PlatformInternalException("Failed to get file", e);
    }
  }

  /** Lists files in Google Drive. */
  public FileStoragePage listFiles(final int pageSize) {
    try {
      final var fileList =
          files()
              .list()
              .setSupportsAllDrives(true)
              .setIncludeItemsFromAllDrives(true)
              .setPageSize(pageSize)
              .setFields("nextPageToken, files(id, name, webViewLink)")
              .execute();

      final var items =
          fileList.getFiles().stream()
              .map(f -> new FileStorageItem(f.getId(), f.getName(), f.getWebViewLink()))
              .toList();

      return new FileStoragePage(items, fileList.getNextPageToken());
    } catch (IOException e) {
      log.error("Failed to list files", e);
      throw new PlatformInternalException("Failed to list files", e);
    }
  }

  private Drive.Files files() {
    return driveService.files();
  }

  private Drive.Permissions permissions() {
    return driveService.permissions();
  }
}
