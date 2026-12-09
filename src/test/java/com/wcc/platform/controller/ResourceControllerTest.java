package com.wcc.platform.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.configuration.SecurityConfig;
import com.wcc.platform.configuration.TestConfig;
import com.wcc.platform.configuration.security.RequiresRole;
import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.platform.type.ResourceType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.domain.resource.ExternalProfilePictureRequest;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.MemberAccessService;
import com.wcc.platform.service.ResourceService;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MultipartFile;

@ActiveProfiles("test")
@Import({SecurityConfig.class, TestConfig.class})
@WebMvcTest(ResourceController.class)
class ResourceControllerTest {

  private static final String CONTENT_TYPE = "image/jpeg";
  private static final String EXTERNAL_URL = "https://example.com/photo.jpg";
  private Long memberId;
  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @MockitoBean private ResourceService resourceService;
  @MockitoBean private AuthService authService;
  @MockitoBean private MemberAccessService memberAccessService;
  private UserAccount.User currentUser;
  private UUID resourceId;
  private Resource resource;
  private MemberProfilePicture profilePicture;
  private MockMultipartFile multipartFile;

  @BeforeEach
  void setUp() {
    currentUser = mock(UserAccount.User.class);
    when(authService.getCurrentUser()).thenReturn(currentUser);
    resourceId = UUID.randomUUID();
    memberId = 42L;

    resource =
        Resource.builder()
            .id(resourceId)
            .name("Test Resource")
            .description("Test Description")
            .fileName("test.jpg")
            .contentType(CONTENT_TYPE)
            .size(1024L)
            .driveFileId("drive-file-id")
            .driveFileLink("https://drive.google.com/file/d/drive-file-id/view")
            .resourceType(ResourceType.EVENT_IMAGE)
            .createdAt(OffsetDateTime.now())
            .updatedAt(OffsetDateTime.now())
            .build();

    profilePicture =
        MemberProfilePicture.builder()
            .memberId(memberId)
            .resourceId(resourceId)
            .resource(resource)
            .build();

    multipartFile =
        new MockMultipartFile("file", "test.jpg", CONTENT_TYPE, "test image content".getBytes());
  }

  @Test
  void uploadResourceShouldReturnCreatedResource() throws Exception {
    when(resourceService.uploadResource(
            any(MultipartFile.class),
            eq("Test Resource"),
            eq("Test Description"),
            eq(ResourceType.EVENT_IMAGE)))
        .thenReturn(resource);

    mockMvc
        .perform(
            multipart("/api/platform/v1/resources")
                .file(multipartFile)
                .param("name", "Test Resource")
                .param("description", "Test Description")
                .param("resourceType", ResourceType.EVENT_IMAGE.name())
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.MULTIPART_FORM_DATA_VALUE))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(resourceId.toString()))
        .andExpect(jsonPath("$.name").value("Test Resource"))
        .andExpect(jsonPath("$.description").value("Test Description"))
        .andExpect(jsonPath("$.fileName").value("test.jpg"))
        .andExpect(jsonPath("$.contentType").value(CONTENT_TYPE))
        .andExpect(jsonPath("$.size").value(1024))
        .andExpect(jsonPath("$.driveFileId").value("drive-file-id"))
        .andExpect(
            jsonPath("$.driveFileLink").value("https://drive.google.com/file/d/drive-file-id/view"))
        .andExpect(jsonPath("$.resourceType").value(ResourceType.EVENT_IMAGE.name()));
  }

  @Test
  void testResourceShouldReturnResource() throws Exception {
    when(resourceService.getResource(resourceId)).thenReturn(resource);

    mockMvc
        .perform(
            get("/api/platform/v1/resources/{id}", resourceId)
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(resourceId.toString()))
        .andExpect(jsonPath("$.name").value("Test Resource"));
  }

  @Test
  void testResourcesByTypeShouldReturnResourceList() throws Exception {
    List<Resource> resources = Collections.singletonList(resource);
    when(resourceService.getResourcesByType(ResourceType.EVENT_IMAGE)).thenReturn(resources);

    mockMvc
        .perform(
            get("/api/platform/v1/resources")
                .param("resourceType", ResourceType.EVENT_IMAGE.name())
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(resourceId.toString()))
        .andExpect(jsonPath("$[0].name").value("Test Resource"));
  }

  @Test
  void searchResourcesByNameShouldReturnResourceList() throws Exception {
    List<Resource> resources = Collections.singletonList(resource);
    when(resourceService.searchResourcesByName("Test")).thenReturn(resources);

    mockMvc
        .perform(
            get("/api/platform/v1/resources/search")
                .param("name", "Test")
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(resourceId.toString()))
        .andExpect(jsonPath("$[0].name").value("Test Resource"));
  }

  @Test
  void deleteResourceShouldReturnNoContent() throws Exception {
    doNothing().when(resourceService).deleteResource(resourceId);

    mockMvc
        .perform(
            delete("/api/platform/v1/resources/{id}", resourceId)
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isNoContent());
  }

  @Test
  void uploadMemberProfilePictureShouldReturnCreatedProfilePicture() throws Exception {
    when(resourceService.uploadMemberProfilePicture(eq(memberId), any(MultipartFile.class)))
        .thenReturn(profilePicture);

    mockMvc
        .perform(
            multipart("/api/platform/v1/resources/member-profile-picture")
                .file(multipartFile)
                .param("memberId", memberId.toString())
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.MULTIPART_FORM_DATA_VALUE))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.memberId").value(memberId))
        .andExpect(jsonPath("$.resourceId").value(resourceId.toString()));

    verify(memberAccessService).requireSelfOrPermission(currentUser, memberId, Permission.USER_WRITE);
  }

  @Test
  @DisplayName(
      "Given a profile picture update failure, when uploading a picture, then hide storage details")
  void shouldReturnProviderNeutralErrorWhenProfilePictureUploadFails() throws Exception {
    when(resourceService.uploadMemberProfilePicture(eq(memberId), any(MultipartFile.class)))
        .thenThrow(
            new PlatformInternalException(
                "Failed to update profile picture", new IllegalStateException("Drive details")));

    mockMvc
        .perform(
            multipart("/api/platform/v1/resources/member-profile-picture")
                .file(multipartFile)
                .param("memberId", memberId.toString())
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.MULTIPART_FORM_DATA_VALUE))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.message").value("Failed to update profile picture"));
  }

  @Test
  @DisplayName(
      "Given a generic resource upload, when checking allowed roles, then exclude mentors and mentees")
  void shouldRestrictGenericResourceUploadToPrivilegedRoles() throws NoSuchMethodException {
    final var method =
        ResourceController.class.getMethod(
            "uploadResource", MultipartFile.class, String.class, String.class, ResourceType.class);
    final RequiresRole requiresRole = method.getAnnotation(RequiresRole.class);

    assertThat(requiresRole).isNotNull();
    assertThat(requiresRole.value())
        .contains(RoleType.ADMIN, RoleType.LEADER, RoleType.MENTORSHIP_ADMIN)
        .doesNotContain(RoleType.MENTOR, RoleType.MENTEE);
  }

  @Test
  void testGetMemberProfilePictureShouldReturnProfilePicture() throws Exception {
    when(resourceService.getMemberProfilePicture(memberId)).thenReturn(profilePicture);

    mockMvc
        .perform(
            get("/api/platform/v1/resources/member-profile-picture/{memberId}", memberId)
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.memberId").value(memberId))
        .andExpect(jsonPath("$.resourceId").value(resourceId.toString()));
  }

  @Test
  void deleteMentorProfilePictureShouldReturnNoContent() throws Exception {
    doNothing().when(resourceService).deleteMemberProfilePicture(memberId);

    mockMvc
        .perform(
            delete("/api/platform/v1/resources/member-profile-picture/{memberId}", memberId)
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isNoContent());
  }

  @Test
  @DisplayName(
      "Given valid request, "
          + "when saving external profile picture link, "
          + "then returns 201 with profile picture")
  void shouldSaveExternalProfilePictureLinkReturnsCreated() throws Exception {
    var request = new ExternalProfilePictureRequest(memberId, EXTERNAL_URL);
    when(resourceService.saveExternalProfilePicture(memberId, EXTERNAL_URL))
        .thenReturn(profilePicture);

    mockMvc
        .perform(
            post("/api/platform/v1/resources/member-profile-picture/link")
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.memberId").value(memberId))
        .andExpect(jsonPath("$.resourceId").value(resourceId.toString()));
  }

  @Test
  @DisplayName("Given invalid URL, when saving external profile picture link, then returns 400")
  void shouldReturn400WhenExternalUrlIsInvalid() throws Exception {
    var request = new ExternalProfilePictureRequest(memberId, "not-a-valid-url");

    mockMvc
        .perform(
            post("/api/platform/v1/resources/member-profile-picture/link")
                .header("X-API-KEY", "test-api-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest());
  }
}
