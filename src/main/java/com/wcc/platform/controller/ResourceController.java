package com.wcc.platform.controller;

import com.wcc.platform.configuration.security.RequiresRole;
import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.platform.type.ResourceType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.domain.resource.ExternalProfilePictureRequest;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.MemberAccessService;
import com.wcc.platform.service.ResourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Controller for managing resources and profile pictures. */
@RestController
@RequestMapping("/api/platform/v1/resources")
@SecurityRequirement(name = "apiKey")
@Tag(
    name = "Platform: Mentorship Resources",
    description = "APIs for managing overall resources like profile pictures")
@AllArgsConstructor
@SuppressWarnings("PMD.ExcessiveImports")
public class ResourceController {

  private final ResourceService resourceService;
  private final AuthService authService;
  private final MemberAccessService memberAccessService;

  /** Uploads a resource. */
  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @RequiresRole({
    RoleType.ADMIN,
    RoleType.LEADER,
    RoleType.MENTORSHIP_ADMIN
  })
  @Operation(
      summary = "Upload a resource",
      security = {@SecurityRequirement(name = "apiKey"), @SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.CREATED)
  public ResponseEntity<Resource> uploadResource(
      @Parameter(description = "File to upload") @RequestPart("file") final MultipartFile file,
      @Parameter(description = "Name of the resource") @RequestParam("name") final String name,
      @Parameter(description = "Description of the resource")
          @RequestParam(value = "description", required = false)
          final String description,
      @Parameter(description = "Type of resource") @RequestParam("resourceType")
          final ResourceType resourceType) {

    final Resource resource = resourceService.uploadResource(file, name, description, resourceType);
    return new ResponseEntity<>(resource, HttpStatus.CREATED);
  }

  /** Gets a resource by ID. */
  @GetMapping("/{id}")
  @Operation(summary = "Get a resource by ID")
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Resource> getResource(
      @Parameter(description = "ID of the resource") @PathVariable final UUID id) {

    final Resource resource = resourceService.getResource(id);
    return ResponseEntity.ok(resource);
  }

  /** Gets resources by type. */
  @GetMapping
  @Operation(summary = "Get resources by type")
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<Resource>> getResourcesByType(
      @Parameter(description = "Type of resources to get") @RequestParam
          final ResourceType resourceType) {

    final List<Resource> resources = resourceService.getResourcesByType(resourceType);
    return ResponseEntity.ok(resources);
  }

  /** Searches for resources by name. */
  @GetMapping("/search")
  @Operation(summary = "Search for resources by name")
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<Resource>> searchResourcesByName(
      @Parameter(description = "Name to search for") @RequestParam final String name) {

    final List<Resource> resources = resourceService.searchResourcesByName(name);
    return ResponseEntity.ok(resources);
  }

  /** Deletes a resource. */
  @DeleteMapping("/{id}")
  @RequiresRole({RoleType.ADMIN, RoleType.LEADER, RoleType.MENTORSHIP_ADMIN})
  @Operation(
      summary = "Delete a resource",
      security = {@SecurityRequirement(name = "apiKey"), @SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public ResponseEntity<Void> deleteResource(
      @Parameter(description = "ID of the resource to delete") @PathVariable final UUID id) {

    resourceService.deleteResource(id);
    return ResponseEntity.noContent().build();
  }

  /** Saves a member's profile picture from an external URL. */
  @PostMapping("/member-profile-picture/link")
  @Operation(
      summary = "Save a member's profile picture from an external URL",
      security = {@SecurityRequirement(name = "apiKey"), @SecurityRequirement(name = "bearerAuth")})
  public ResponseEntity<MemberProfilePicture> saveExternalProfilePicture(
      @Valid @RequestBody final ExternalProfilePictureRequest request) {

    memberAccessService.requireSelfOrPermission(
        authService.getCurrentUser(), request.memberId(), Permission.USER_WRITE);
    final var profilePicture =
        resourceService.saveExternalProfilePicture(request.memberId(), request.externalUrl());
    return new ResponseEntity<>(profilePicture, HttpStatus.CREATED);
  }

  /** Uploads a member's profile picture. */
  @PostMapping(value = "/member-profile-picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(
      summary = "Upload a member's profile picture",
      security = {@SecurityRequirement(name = "apiKey"), @SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.CREATED)
  public ResponseEntity<MemberProfilePicture> uploadMemberProfilePicture(
      @Parameter(description = "Id of the member", in = ParameterIn.QUERY) @RequestParam("memberId")
          final Long memberId,
      @RequestPart("file") final MultipartFile file) {

    memberAccessService.requireSelfOrPermission(
        authService.getCurrentUser(), memberId, Permission.USER_WRITE);
    final var profilePicture = resourceService.uploadMemberProfilePicture(memberId, file);
    return new ResponseEntity<>(profilePicture, HttpStatus.CREATED);
  }

  /** Gets a mentor's profile picture. */
  @GetMapping("/member-profile-picture/{memberId}")
  @Operation(summary = "Get a member's profile picture")
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<MemberProfilePicture> getMemberProfilePicture(
      @Parameter(description = "Id of the member") @PathVariable final Long memberId) {

    final var profilePicture = resourceService.getMemberProfilePicture(memberId);
    return ResponseEntity.ok(profilePicture);
  }

  /** Deletes a mentor's profile picture. */
  @DeleteMapping("/member-profile-picture/{memberId}")
  @Operation(
      summary = "Delete a member's profile picture",
      security = {@SecurityRequirement(name = "apiKey"), @SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public ResponseEntity<Void> deleteMemberProfilePicture(
      @Parameter(description = "Id of the member") @PathVariable final Long memberId) {

    memberAccessService.requireSelfOrPermission(
        authService.getCurrentUser(), memberId, Permission.USER_WRITE);
    resourceService.deleteMemberProfilePicture(memberId);
    return ResponseEntity.noContent().build();
  }
}
