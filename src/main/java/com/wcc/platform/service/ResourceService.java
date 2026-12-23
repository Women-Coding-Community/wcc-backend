package com.wcc.platform.service;

import com.wcc.platform.configuration.EvictMentorshipCaches;
import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.exceptions.ResourceNotFoundException;
import com.wcc.platform.domain.platform.type.ResourceType;
import com.wcc.platform.domain.resource.GoogleDriveImageUrl;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.repository.FileStorageRepository;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.ResourceRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.AllArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Service for managing resources and profile pictures. */
@Service
@AllArgsConstructor
public class ResourceService {

  private final ResourceRepository resourceRepo;
  private final MemberProfilePictureRepository profilePicRepo;
  private final FileStorageRepository fileStorageRepo;
  private final MemberRepository memberRepository;

  /** Uploads a resource to Google Drive and stores its metadata in the database. */
  @Transactional
  public Resource uploadResource(
      final MultipartFile file,
      final String name,
      final String description,
      final ResourceType resourceType) {
    return saveAndUploadResource(file, name, description, resourceType);
  }

  /** Deletes a mentor's profile picture. */
  @Transactional
  @EvictMentorshipCaches
  public void deleteMemberProfilePicture(final Long memberId) {
    memberRepository.findById(memberId).orElseThrow(() -> new MemberNotFoundException(memberId));
    try {
      deleteProfileBy(memberId);
    } catch (PlatformInternalException e) {
      throw new PlatformInternalException("Failed to delete profile picture", e);
    }
  }

  /** Deletes a resource. */
  @Transactional
  @EvictMentorshipCaches
  public void deleteResource(final UUID id) {
    deleteResourceBy(id);
  }

  /**
   * Uploads a member's profile picture, replacing any existing one.
   *
   * <p>The file is uploaded before the member row is locked, so a slow upload does not block other
   * writes to the member. The lock is then held only while the old picture is swapped for the new
   * one. If the swap fails, the uploaded file is deleted from storage.
   *
   * @param memberId the member's identifier
   * @param file the picture to upload
   * @return the member's new profile picture
   * @throws MemberNotFoundException if the member does not exist
   */
  @Transactional
  @EvictMentorshipCaches
  public MemberProfilePicture uploadMemberProfilePicture(
      final Long memberId, final MultipartFile file) {
    memberRepository.findById(memberId).orElseThrow(() -> new MemberNotFoundException(memberId));
    try {
      return uploadAndReplaceProfilePicture(memberId, file);
    } catch (PlatformInternalException e) {
      throw new PlatformInternalException("Failed to update profile picture", e);
    }
  }

  /** Gets a resource by ID. */
  public Resource getResource(final UUID id) {
    return resourceRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException(id));
  }

  /** Gets resources by type. */
  public List<Resource> getResourcesByType(final ResourceType resourceType) {
    return resourceRepo.findByType(resourceType);
  }

  /** Searches for resources by name. */
  public List<Resource> searchResourcesByName(final String name) {
    return resourceRepo.findByNameContaining(name);
  }

  /** Gets a mentor's profile picture. */
  public MemberProfilePicture getMemberProfilePicture(final Long memberId) {
    return profilePicRepo
        .findByMemberId(memberId)
        .orElseThrow(() ->
            new ResourceNotFoundException("Profile picture not found for the member: " + memberId));
  }

  /**
   * Finds a member's profile picture as an {@link Image}, returning empty when none exists.
   *
   * @param memberId the member's identifier
   * @return an Optional containing the profile picture Image, or empty if not found
   */
  public Optional<Image> findProfilePictureImage(final Long memberId) {
    return profilePicRepo
        .findByMemberId(memberId)
        .map(MemberProfilePicture::getResource)
        .map(resource ->
            new Image(
                GoogleDriveImageUrl.toBrowserLoadableUrl(resource.getDriveFileLink()),
                StringUtils.defaultIfEmpty(resource.getName(), "Profile picture"),
                ImageType.DESKTOP));
  }

  /**
   * Uploads the file, then locks the member and swaps the new picture in. If anything fails after
   * the upload, the uploaded file is deleted from storage; a failure of that cleanup is attached to
   * the original exception as suppressed instead of replacing it.
   *
   * <p>Any runtime failure must trigger the cleanup and is always rethrown unchanged, which is why
   * the generic exception is caught here.
   *
   * @param memberId the member's identifier
   * @param file the picture to upload
   * @return the member's new profile picture
   */
  @SuppressWarnings("PMD.AvoidCatchingGenericException")
  private MemberProfilePicture uploadAndReplaceProfilePicture(
      final Long memberId, final MultipartFile file) {
    final Resource resource =
        saveAndUploadResource(
            file, StringUtils.EMPTY, StringUtils.EMPTY, ResourceType.PROFILE_PICTURE);

    try {
      lockMember(memberId);
      return replaceProfilePicture(memberId, resource);
    } catch (RuntimeException e) {
      try {
        fileStorageRepo.deleteFile(resource.getDriveFileId());
      } catch (PlatformInternalException cleanupFailure) {
        e.addSuppressed(cleanupFailure);
      }
      throw e;
    }
  }

  /**
   * Locks the member row so that concurrent profile picture writes for it are serialized.
   *
   * @param memberId the member's identifier
   * @throws MemberNotFoundException if the member does not exist
   */
  private void lockMember(final Long memberId) {
    if (!memberRepository.lockById(memberId)) {
      throw new MemberNotFoundException(memberId);
    }
  }

  /**
   * Removes the member's current profile picture, if any, and links the given resource instead.
   * Callers must hold the member row lock.
   *
   * @param memberId the member's identifier
   * @param resource the stored resource to use as the new picture
   * @return the member's new profile picture
   */
  private MemberProfilePicture replaceProfilePicture(final Long memberId, final Resource resource) {
    final Optional<MemberProfilePicture> existingPicture = profilePicRepo.findByMemberId(memberId);

    if (existingPicture.isPresent()) {
      deleteResourceBy(existingPicture.get().getResourceId());
      profilePicRepo.deleteByMemberId(memberId);
    }

    final MemberProfilePicture profilePicture =
        MemberProfilePicture.builder()
            .memberId(memberId)
            .resourceId(resource.getId())
            .resource(resource)
            .build();

    return profilePicRepo.create(profilePicture);
  }

  /** Saves a member's profile picture from an external URL. */
  @Transactional
  @EvictMentorshipCaches
  public MemberProfilePicture saveExternalProfilePicture(
      final Long memberId, final String externalUrl) {
    lockMember(memberId);

    final Resource resource =
        Resource.builder()
            .id(UUID.randomUUID())
            .name(StringUtils.EMPTY)
            .description(StringUtils.EMPTY)
            .fileName(StringUtils.EMPTY)
            .contentType(StringUtils.EMPTY)
            .size(0L)
            .driveFileLink(externalUrl)
            .resourceType(ResourceType.PROFILE_PICTURE)
            .build();

    try {
      return replaceProfilePicture(memberId, resourceRepo.create(resource));
    } catch (PlatformInternalException e) {
      throw new PlatformInternalException("Failed to update profile picture", e);
    }
  }

  private void deleteResourceBy(final UUID resourceId) {
    final var resource = getResource(resourceId);
    profilePicRepo.deleteById(resourceId);
    resourceRepo.deleteById(resourceId);
    if (resource.getDriveFileId() != null) {
      fileStorageRepo.deleteFile(resource.getDriveFileId());
    }
  }

  private void deleteProfileBy(final Long memberId) {
    final var profilePicture = getMemberProfilePicture(memberId);
    deleteResourceBy(profilePicture.getResourceId());
  }

  private Resource saveAndUploadResource(
      final MultipartFile file,
      final String name,
      final String description,
      final ResourceType resourceType) {

    final var folder = resourceType.toFolderId(fileStorageRepo.getFolders());
    final var fileStored = fileStorageRepo.uploadFile(file, folder);

    final Resource resource =
        Resource.builder()
            .id(UUID.randomUUID())
            .name(name)
            .description(description)
            .fileName(file.getOriginalFilename())
            .contentType(file.getContentType())
            .size(file.getSize())
            .driveFileId(fileStored.id())
            .driveFileLink(fileStored.webLink())
            .resourceType(resourceType)
            .build();

    return resourceRepo.create(resource);
  }
}
