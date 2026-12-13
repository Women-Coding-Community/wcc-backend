package com.wcc.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.exceptions.ResourceNotFoundException;
import com.wcc.platform.domain.platform.filestorage.FileStored;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.ResourceType;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.properties.FolderStorageProperties;
import com.wcc.platform.repository.FileStorageRepository;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.ResourceRepository;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("PMD.TooManyMethods")
class ResourceServiceTest {

  @Mock private ResourceRepository resourceRepository;
  @Mock private MemberProfilePictureRepository repository;
  @Mock private FileStorageRepository fileStorageRepository;
  @Mock private MemberRepository memberRepository;
  @InjectMocks private ResourceService resourceService;

  private UUID resourceId;
  private Long memberId;
  private Resource resource;
  private Member member;
  private MemberProfilePicture profilePicture;
  private MultipartFile multipartFile;
  private FileStored fileStored;

  @BeforeEach
  void setUp() {
    var folders = new FolderStorageProperties();
    folders.setImagesFolder("images-folder-id");
    folders.setMentorsProfileFolder("mentors-profile-folder-id");
    folders.setResourcesFolder("resources-folder-id");
    folders.setEventsFolder("events-folder-id");
    folders.setMentorsFolder("mentors-folder-id");

    org.mockito.Mockito.lenient().when(fileStorageRepository.getFolders()).thenReturn(folders);

    resourceId = UUID.randomUUID();
    memberId = 42L;
    member = Member.builder().id(memberId).build();

    resource =
        Resource.builder()
            .id(resourceId)
            .name("Test Resource")
            .description("Test Description")
            .fileName("test.jpg")
            .contentType("image/jpeg")
            .size(1024L)
            .driveFileId("drive-file-id")
            .driveFileLink("https://drive.google.com/file/d/drive-file-id/view")
            .resourceType(ResourceType.EVENT_IMAGE)
            .build();

    profilePicture =
        MemberProfilePicture.builder()
            .memberId(memberId)
            .resourceId(resourceId)
            .resource(resource)
            .build();

    multipartFile = new MockMultipartFile("file", "test.jpg", "", "test image content".getBytes());

    fileStored =
        new FileStored("drive-file-id", "https://drive.google.com/file/d/drive-file-id/view");
  }

  @Test
  void uploadResourceShouldReturnCreatedResource() {
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);

    Resource result =
        resourceService.uploadResource(
            multipartFile, "Test Resource", "Test Description", ResourceType.EVENT_IMAGE);

    assertNotNull(result);
    assertEquals(resourceId, result.getId());
    assertEquals("Test Resource", result.getName());
    assertEquals("Test Description", result.getDescription());
    assertEquals("test.jpg", result.getFileName());
    assertEquals("image/jpeg", result.getContentType());
    assertEquals(1024L, result.getSize());
    assertEquals("drive-file-id", result.getDriveFileId());
    assertEquals("https://drive.google.com/file/d/drive-file-id/view", result.getDriveFileLink());
    assertEquals(ResourceType.EVENT_IMAGE, result.getResourceType());

    verify(fileStorageRepository, times(1)).uploadFile(any(MultipartFile.class), anyString());
    verify(resourceRepository, times(1)).create(any(Resource.class));
  }

  @Test
  void testGetResourceShouldReturnResourceWhenResourceExists() {
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resource));

    Resource result = resourceService.getResource(resourceId);

    assertNotNull(result);
    assertEquals(resourceId, result.getId());
    assertEquals("Test Resource", result.getName());

    verify(resourceRepository, times(1)).findById(resourceId);
  }

  @Test
  void testGetResourceShouldThrowResourceNotFoundExceptionWhenResourceDoesNotExist() {
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.empty());

    assertThrows(ResourceNotFoundException.class, () -> resourceService.getResource(resourceId));

    verify(resourceRepository, times(1)).findById(resourceId);
  }

  @Test
  void testGetResourcesByTypeShouldReturnResourceList() {
    List<Resource> resources = Collections.singletonList(resource);
    when(resourceRepository.findByType(ResourceType.EVENT_IMAGE)).thenReturn(resources);

    List<Resource> result = resourceService.getResourcesByType(ResourceType.EVENT_IMAGE);

    assertNotNull(result);
    assertEquals(1, result.size());
    assertEquals(resourceId, result.getFirst().getId());

    verify(resourceRepository, times(1)).findByType(ResourceType.EVENT_IMAGE);
  }

  @Test
  void searchResourcesByNameShouldReturnResourceList() {
    List<Resource> resources = Collections.singletonList(resource);
    when(resourceRepository.findByNameContaining("Test")).thenReturn(resources);

    List<Resource> result = resourceService.searchResourcesByName("Test");

    assertNotNull(result);
    assertEquals(1, result.size());
    assertEquals(resourceId, result.getFirst().getId());

    verify(resourceRepository, times(1)).findByNameContaining("Test");
  }

  @Test
  void deleteResourceShouldDeleteResource() {
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resource));
    doNothing().when(fileStorageRepository).deleteFile(anyString());
    doNothing().when(resourceRepository).deleteById(any(UUID.class));

    resourceService.deleteResource(resourceId);

    verify(resourceRepository, times(1)).findById(resourceId);
    verify(fileStorageRepository, times(1)).deleteFile("drive-file-id");
    // Ensure dependent mentor_profile_picture entries are deleted first

    verify(resourceRepository, times(1)).deleteById(resourceId);
  }

  @Test
  @DisplayName(
      "Given a member without a picture, when uploading one, then the file is uploaded before the"
          + " member is locked and the picture is linked")
  void uploadProfilePictureShouldReturnCreatedProfilePictureWhenMentorDoesNotHaveProfilePicture() {
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenReturn(Optional.empty());
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(repository.create(any(MemberProfilePicture.class))).thenReturn(profilePicture);

    var result = resourceService.uploadMemberProfilePicture(memberId, multipartFile);

    InOrder order = inOrder(memberRepository, fileStorageRepository, repository);
    order.verify(memberRepository).findById(memberId);
    order.verify(fileStorageRepository).uploadFile(any(MultipartFile.class), anyString());
    order.verify(memberRepository).lockById(memberId);
    order.verify(repository).findByMemberId(memberId);

    assertNotNull(result);
    assertEquals(memberId, result.getMemberId());
    assertEquals(resourceId, result.getResourceId());

    verify(repository, times(1)).findByMemberId(memberId);
    verify(fileStorageRepository, times(1)).uploadFile(any(MultipartFile.class), anyString());
    verify(resourceRepository, times(1)).create(any(Resource.class));
    verify(repository, times(1)).create(any(MemberProfilePicture.class));
  }

  @Test
  void testGetMentorProfileShouldReturnProfilePictureWhenProfilePictureExists() {
    when(repository.findByMemberId(memberId)).thenReturn(Optional.of(profilePicture));

    MemberProfilePicture result = resourceService.getMemberProfilePicture(memberId);

    assertNotNull(result);
    assertEquals(memberId, result.getMemberId());
    assertEquals(resourceId, result.getResourceId());

    verify(repository, times(1)).findByMemberId(memberId);
  }

  @Test
  void testGetMentorProfileShouldThrowExceptionWhenProfilePictureDoesNotExist() {
    when(repository.findByMemberId(memberId)).thenReturn(Optional.empty());

    assertThrows(
        ResourceNotFoundException.class, () -> resourceService.getMemberProfilePicture(memberId));

    verify(repository, times(1)).findByMemberId(memberId);
  }

  @Test
  void testDeleteMentorProfilePictureShouldDeleteProfileByPicture() {
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resource));
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(repository.findByMemberId(memberId)).thenReturn(Optional.of(profilePicture));
    doNothing().when(fileStorageRepository).deleteFile(anyString());
    doNothing().when(resourceRepository).deleteById(any(UUID.class));

    resourceService.deleteMemberProfilePicture(memberId);

    verify(repository, times(1)).findByMemberId(memberId);
    verify(resourceRepository, times(1)).findById(resourceId);
    verify(fileStorageRepository, times(1)).deleteFile("drive-file-id");
    verify(resourceRepository, times(1)).deleteById(resourceId);
  }

  @Test
  void giveMemberDoesNotExistWhenDeletePhotoThenThrowsNotFoundException() {
    when(memberRepository.findById(memberId)).thenReturn(Optional.empty());

    Class<MemberNotFoundException> expected = MemberNotFoundException.class;
    assertThrows(expected, () -> resourceService.deleteMemberProfilePicture(memberId));
  }

  @Test
  @DisplayName(
      "Given valid member and URL, "
          + "when saving external profile picture, "
          + "then returns created profile picture")
  void shouldSaveExternalProfilePictureWhenMemberExistsAndNoPreviousPicture() {
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenReturn(Optional.empty());
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(repository.create(any(MemberProfilePicture.class))).thenReturn(profilePicture);

    var result =
        resourceService.saveExternalProfilePicture(memberId, "https://example.com/photo.jpg");

    assertThat(result).isEqualTo(profilePicture);
    verify(repository).findByMemberId(memberId);
    verify(resourceRepository).create(any(Resource.class));
    verify(repository).create(any(MemberProfilePicture.class));
  }

  @Test
  @DisplayName(
      "Given member with existing picture, "
          + "when saving external profile picture, "
          + "then replaces previous picture")
  void shouldReplaceExistingPictureWhenSavingExternalProfilePicture() {
    var externalResource =
        Resource.builder()
            .id(resourceId)
            .name("")
            .description("")
            .fileName("")
            .contentType("")
            .size(0L)
            .driveFileLink("https://example.com/photo.jpg")
            .resourceType(ResourceType.PROFILE_PICTURE)
            .build();

    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenReturn(Optional.of(profilePicture));
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(externalResource));
    doNothing().when(resourceRepository).deleteById(any(UUID.class));
    when(resourceRepository.create(any(Resource.class))).thenReturn(externalResource);
    when(repository.create(any(MemberProfilePicture.class))).thenReturn(profilePicture);

    var result =
        resourceService.saveExternalProfilePicture(memberId, "https://example.com/photo.jpg");

    InOrder order = inOrder(memberRepository, repository);
    order.verify(memberRepository).lockById(memberId);
    order.verify(repository).findByMemberId(memberId);

    assertThat(result).isEqualTo(profilePicture);
    verify(repository).deleteByMemberId(memberId);
    verify(resourceRepository).deleteById(resourceId);
    verify(repository).create(any(MemberProfilePicture.class));
  }

  @Test
  @DisplayName(
      "Given member does not exist, "
          + "when saving external profile picture, "
          + "then throws MemberNotFoundException")
  void shouldThrowMemberNotFoundWhenSavingExternalProfilePictureForUnknownMember() {
    when(memberRepository.lockById(memberId)).thenReturn(false);

    assertThatThrownBy(
            () ->
                resourceService.saveExternalProfilePicture(
                    memberId, "https://example.com/photo.jpg"))
        .isInstanceOf(MemberNotFoundException.class);
  }

  @Test
  @DisplayName(
      "Given resource with null driveFileId, "
          + "when deleting resource, "
          + "then skips file storage deletion")
  void shouldSkipFileStorageDeletionWhenDriveFileIdIsNull() {
    var resourceWithoutDriveFile =
        Resource.builder()
            .id(resourceId)
            .name("")
            .fileName("")
            .contentType("")
            .size(0L)
            .driveFileLink("https://example.com/photo.jpg")
            .resourceType(ResourceType.PROFILE_PICTURE)
            .build();

    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resourceWithoutDriveFile));
    doNothing().when(resourceRepository).deleteById(any(UUID.class));

    resourceService.deleteResource(resourceId);

    verify(resourceRepository).deleteById(resourceId);
    verify(fileStorageRepository, times(0)).deleteFile(anyString());
  }

  @Test
  @DisplayName(
      "Given the member is deleted during the upload, when locking it, then the uploaded file is"
          + " deleted and MemberNotFoundException is thrown")
  void uploadMemberProfilePictureShouldDeleteUploadedFileWhenMemberIsGoneAtLockTime() {
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(memberRepository.lockById(memberId)).thenReturn(false);

    assertThatThrownBy(() -> resourceService.uploadMemberProfilePicture(memberId, multipartFile))
        .isInstanceOf(MemberNotFoundException.class);

    verify(fileStorageRepository).deleteFile("drive-file-id");
    verify(repository, times(0)).create(any(MemberProfilePicture.class));
  }

  @Test
  @DisplayName(
      "Given a runtime failure during picture replacement, when uploading a picture, then the uploaded"
          + " file is deleted and the failure is propagated")
  void uploadMemberProfilePictureShouldDeleteUploadedFileWhenSwapFailsWithRuntimeException() {
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenThrow(new IllegalStateException("lookup failed"));

    assertThatThrownBy(() -> resourceService.uploadMemberProfilePicture(memberId, multipartFile))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("lookup failed");

    verify(fileStorageRepository).deleteFile("drive-file-id");
    verify(repository, times(0)).create(any(MemberProfilePicture.class));
  }

  @Test
  @DisplayName(
      "Given a member with a picture, when uploading a new one, then the old picture is replaced"
          + " while the member is locked")
  void uploadMemberProfilePictureShouldReplaceExistingPicture() {
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenReturn(Optional.of(profilePicture));
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resource));
    doNothing().when(fileStorageRepository).deleteFile(anyString());
    doNothing().when(resourceRepository).deleteById(any(UUID.class));
    // After deleting old, proceed to upload new
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(repository.create(any(MemberProfilePicture.class))).thenReturn(profilePicture);

    var result = resourceService.uploadMemberProfilePicture(memberId, multipartFile);

    InOrder order = inOrder(memberRepository, fileStorageRepository, repository);
    order.verify(memberRepository).findById(memberId);
    order.verify(fileStorageRepository).uploadFile(any(MultipartFile.class), anyString());
    order.verify(memberRepository).lockById(memberId);
    order.verify(repository).findByMemberId(memberId);

    assertNotNull(result);
    assertEquals(memberId, result.getMemberId());
    assertEquals(resourceId, result.getResourceId());

    // Ensure old resource and linkage are removed
    verify(repository, times(1)).findByMemberId(memberId);
    verify(resourceRepository, times(1)).findById(resourceId);
    verify(fileStorageRepository, times(1)).deleteFile("drive-file-id");
    verify(repository, times(1)).deleteByMemberId(memberId);
    verify(repository, times(1)).deleteByMemberId(memberId);

    // Ensure new resource and profile picture are created
    verify(fileStorageRepository, times(1)).uploadFile(any(MultipartFile.class), anyString());
    verify(resourceRepository, times(1)).create(any(Resource.class));
    verify(repository, times(1)).create(any(MemberProfilePicture.class));
  }

  @Test
  @DisplayName(
      "Given old profile picture cleanup fails, "
          + "when replacing profile picture, "
          + "then return a provider-neutral error and preserve the cause")
  void shouldHideStorageFailureWhenReplacingProfilePicture() {
    var uploadedResource = resource.toBuilder().id(UUID.randomUUID()).driveFileId("new-id").build();
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(uploadedResource);
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenReturn(Optional.of(profilePicture));
    when(resourceRepository.findById(resourceId)).thenReturn(Optional.of(resource));
    var storageFailure =
        new PlatformInternalException("Failed to delete file", new IllegalStateException("details"));
    doThrow(storageFailure).when(fileStorageRepository).deleteFile("drive-file-id");

    assertThatThrownBy(() -> resourceService.uploadMemberProfilePicture(memberId, multipartFile))
        .isInstanceOf(PlatformInternalException.class)
        .hasMessage("Failed to update profile picture")
        .hasCause(storageFailure);
    verify(fileStorageRepository).deleteFile("new-id");
  }

  @Test
  @DisplayName(
      "Given the swap fails and deleting the uploaded file also fails, "
          + "when uploading a picture, "
          + "then the original failure is kept and the cleanup failure is suppressed")
  void shouldKeepOriginalFailureWhenUploadedFileCleanupFails() {
    var swapFailure = new IllegalStateException("lookup failed");
    var cleanupFailure = new PlatformInternalException("Failed to delete file", null);
    when(memberRepository.findById(memberId)).thenReturn(Optional.of(member));
    when(fileStorageRepository.uploadFile(any(MultipartFile.class), anyString()))
        .thenReturn(fileStored);
    when(resourceRepository.create(any(Resource.class))).thenReturn(resource);
    when(memberRepository.lockById(memberId)).thenReturn(true);
    when(repository.findByMemberId(memberId)).thenThrow(swapFailure);
    doThrow(cleanupFailure).when(fileStorageRepository).deleteFile("drive-file-id");

    assertThatThrownBy(() -> resourceService.uploadMemberProfilePicture(memberId, multipartFile))
        .isSameAs(swapFailure)
        .satisfies(e -> assertThat(e.getSuppressed()).containsExactly(cleanupFailure));
  }
}
