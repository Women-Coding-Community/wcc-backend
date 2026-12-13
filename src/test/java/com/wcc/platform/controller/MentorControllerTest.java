package com.wcc.platform.controller;

import static com.wcc.platform.factories.MockMvcRequestFactory.getRequest;
import static com.wcc.platform.factories.MockMvcRequestFactory.postRequest;
import static com.wcc.platform.factories.SetupMentorFactories.createMentorDtoTest;
import static com.wcc.platform.factories.SetupMentorFactories.createMentorTest;
import static com.wcc.platform.factories.SetupMentorFactories.createUpdatedMentorTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.configuration.SecurityConfig;
import com.wcc.platform.configuration.TestConfig;
import com.wcc.platform.configuration.security.RequiresRole;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.MentorStatusException;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.MentorshipService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Unit test for MentorController. */
@ActiveProfiles("test")
@Import({SecurityConfig.class, TestConfig.class})
@WebMvcTest(MentorController.class)
class MentorControllerTest {

  private static final String API_MENTORS = "/api/platform/v1/mentors";
  private static final String API_KEY_HEADER = "X-API-KEY";
  private static final String API_KEY_VALUE = "test-api-key";
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired private MockMvc mockMvc;
  @MockitoBean private MentorshipService mentorshipService;
  @MockitoBean private AuthService authService;

  @Test
  @DisplayName("Given mentors exist, when getting all mentors, then return 200 OK")
  void shouldGetAllMentorsAndReturnOk() throws Exception {
    List<MentorDto> mockMentors = List.of(createMentorTest("Jane").toDto());
    when(mentorshipService.getAllMentors()).thenReturn(mockMentors);

    mockMvc
        .perform(getRequest(API_MENTORS).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()", is(1)))
        .andExpect(jsonPath("$[0].id", is(1)))
        .andExpect(jsonPath("$[0].fullName", is("Jane")));
  }

  @Test
  @DisplayName("Given valid mentor DTO, when creating mentor, then return 201 Created")
  void shouldCreateMentorAndReturnCreated() throws Exception {
    var mentorRequestBody = createMentorDtoTest(1L, MemberType.MENTOR);
    var returnedMentor = createMentorTest("Jane");
    when(mentorshipService.create(any(Mentor.class))).thenReturn(returnedMentor);

    mockMvc
        .perform(postRequest(API_MENTORS, mentorRequestBody))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id", is(1)))
        .andExpect(jsonPath("$.fullName", is("Jane")))
        .andExpect(jsonPath("$.profileStatus", is("PENDING")));
  }

  @Test
  @DisplayName("Given valid mentor ID and DTO, when updating mentor, then return 200 OK")
  void shouldUpdateMentorAndReturnOk() throws Exception {
    Long mentorId = 1L;
    Mentor existingMentor = createMentorTest();
    MentorDto mentorDto = createMentorTest().toDto();
    Mentor updatedMentor = createUpdatedMentorTest(existingMentor, mentorDto);

    when(mentorshipService.updateMentor(eq(mentorId), any(MentorDto.class)))
        .thenReturn(updatedMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.put(API_MENTORS + "/" + mentorId)
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mentorDto)))
        .andExpect(status().isOk());
  }

  @Test
  @DisplayName("Given valid mentor ID and DTO, when updating mentor, then return updated fields")
  void shouldUpdateMentorAndReturnUpdatedFields() throws Exception {
    Long mentorId = 1L;
    Mentor existingMentor = createMentorTest();
    MentorDto mentorDto = createMentorTest().toDto();
    Mentor updatedMentor = createUpdatedMentorTest(existingMentor, mentorDto);

    when(mentorshipService.updateMentor(eq(mentorId), any(MentorDto.class)))
        .thenReturn(updatedMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.put(API_MENTORS + "/" + mentorId)
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mentorDto)))
        .andExpect(jsonPath("$.id", is(1)))
        .andExpect(jsonPath("$.bio", is(updatedMentor.getBio())))
        .andExpect(jsonPath("$.spokenLanguages", hasSize(2)))
        .andExpect(
            jsonPath("$.spokenLanguages[0]", is(updatedMentor.getSpokenLanguages().getFirst())))
        .andExpect(jsonPath("$.spokenLanguages[1]", is(updatedMentor.getSpokenLanguages().get(1))))
        .andExpect(
            jsonPath("$.skills.yearsExperience", is(updatedMentor.getSkills().yearsExperience())))
        .andExpect(jsonPath("$.skills.areas", hasSize(1)))
        .andExpect(
            jsonPath(
                "$.skills.areas[0].technicalArea",
                is(updatedMentor.getSkills().areas().get(0).technicalArea().toString())))
        .andExpect(jsonPath("$.skills.languages", hasSize(2)))
        .andExpect(
            jsonPath(
                "$.skills.languages[0].language",
                is(updatedMentor.getSkills().languages().get(0).language().toString())))
        .andExpect(
            jsonPath(
                "$.skills.languages[1].language",
                is(updatedMentor.getSkills().languages().get(1).language().toString())))
        .andExpect(
            jsonPath(
                "$.menteeSection.idealMentee", is(updatedMentor.getMenteeSection().idealMentee())))
        .andExpect(
            jsonPath(
                "$.menteeSection.additional", is(updatedMentor.getMenteeSection().additional())))
        .andExpect(jsonPath("$.menteeSection.adHoc", hasSize(1)))
        .andExpect(
            jsonPath(
                "$.menteeSection.adHoc[0].month",
                is(updatedMentor.getMenteeSection().adHoc().get(0).month().toString())));
  }

  @Test
  @DisplayName("Given non-existent mentor ID, when updating mentor, then return 404 Not Found")
  void shouldReturnNotFoundWhenUpdatingNonExistentMentor() throws Exception {
    Long nonExistentMentorId = 999L;
    MentorDto mentorDto = createMentorTest().toDto();

    when(mentorshipService.updateMentor(eq(nonExistentMentorId), any(MentorDto.class)))
        .thenThrow(new MemberNotFoundException(nonExistentMentorId));

    mockMvc
        .perform(
            MockMvcRequestBuilders.put(API_MENTORS + "/" + nonExistentMentorId)
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mentorDto)))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName(
      "Given pending mentor, when accept is called, then returns 200 OK with ACTIVE status")
  void shouldAcceptMentorAndReturnOk() throws Exception {
    Long mentorId = 1L;
    Mentor pendingMentor = createMentorTest("Jane");
    MentorDto mentorDto = createMentorDtoTest(mentorId, MemberType.MENTOR);
    mentorDto =
        MentorDto.mentorDtoBuilder()
            .id(mentorDto.getId())
            .fullName(mentorDto.getFullName())
            .position(mentorDto.getPosition())
            .email(mentorDto.getEmail())
            .slackDisplayName(mentorDto.getSlackDisplayName())
            .country(mentorDto.getCountry())
            .city(mentorDto.getCity())
            .companyName(mentorDto.getCompanyName())
            .images(mentorDto.getImages())
            .network(mentorDto.getNetwork())
            .profileStatus(ProfileStatus.ACTIVE)
            .spokenLanguages(mentorDto.getSpokenLanguages())
            .bio(mentorDto.getBio())
            .skills(mentorDto.getSkills())
            .menteeSection(mentorDto.getMenteeSection())
            .feedbackSection(mentorDto.getFeedbackSection())
            .resources(mentorDto.getResources())
            .build();

    Mentor acceptedMentor = createUpdatedMentorTest(pendingMentor, mentorDto);

    when(mentorshipService.activateMentor(mentorId)).thenReturn(acceptedMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/accept")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id", is(1)))
        .andExpect(jsonPath("$.fullName", is(acceptedMentor.getFullName())))
        .andExpect(jsonPath("$.profileStatus", is("ACTIVE")));
  }

  @Test
  @DisplayName(
      "Given mentor already accepted (ACTIVE), when accept is called again, then"
          + " returns 409 Conflict")
  void shouldReturnConflictWhenAcceptingAlreadyActiveMentor() throws Exception {
    Long mentorId = 1L;

    when(mentorshipService.activateMentor(mentorId))
        .thenThrow(new MentorStatusException("Mentor with ID " + mentorId + " is already active"));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/accept")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message", is("Mentor with ID " + mentorId + " is already active")));
  }

  @Test
  @DisplayName("Given non-existent mentor, when accept is called, then returns 404 Not Found")
  void shouldReturnNotFoundWhenAcceptingNonExistentMentor() throws Exception {
    Long nonExistentMentorId = 999L;

    when(mentorshipService.activateMentor(nonExistentMentorId))
        .thenThrow(new MemberNotFoundException(nonExistentMentorId));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + nonExistentMentorId + "/accept")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName(
      "Given pending mentor, when reject is called, then returns 200 OK with REJECTED status")
  void shouldRejectMentorAndReturnOk() throws Exception {
    Long mentorId = 1L;
    Mentor pendingMentor = createMentorTest("Jane");
    MentorDto mentorDto = createMentorDtoTest(mentorId, MemberType.MENTOR);
    mentorDto =
        MentorDto.mentorDtoBuilder()
            .id(mentorDto.getId())
            .fullName(mentorDto.getFullName())
            .position(mentorDto.getPosition())
            .email(mentorDto.getEmail())
            .slackDisplayName(mentorDto.getSlackDisplayName())
            .country(mentorDto.getCountry())
            .city(mentorDto.getCity())
            .companyName(mentorDto.getCompanyName())
            .images(mentorDto.getImages())
            .network(mentorDto.getNetwork())
            .profileStatus(ProfileStatus.REJECTED)
            .spokenLanguages(mentorDto.getSpokenLanguages())
            .bio(mentorDto.getBio())
            .skills(mentorDto.getSkills())
            .menteeSection(mentorDto.getMenteeSection())
            .feedbackSection(mentorDto.getFeedbackSection())
            .resources(mentorDto.getResources())
            .build();

    Mentor rejectedMentor = createUpdatedMentorTest(pendingMentor, mentorDto);

    String rejectionReason = "Not a good fit at this time";
    when(mentorshipService.rejectMentor(mentorId, rejectionReason)).thenReturn(rejectedMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content("{\"reason\": \"" + rejectionReason + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id", is(1)))
        .andExpect(jsonPath("$.fullName", is(rejectedMentor.getFullName())))
        .andExpect(jsonPath("$.profileStatus", is("REJECTED")));
  }

  @Test
  @DisplayName(
      "Given mentor already rejected (REJECTED), when reject is called again, then"
          + " returns 409 Conflict")
  void shouldReturnConflictWhenRejectingAlreadyRejectedMentor() throws Exception {
    Long mentorId = 1L;
    String rejectionReason = "Not a good fit at this time";

    when(mentorshipService.rejectMentor(eq(mentorId), any()))
        .thenThrow(
            new MentorStatusException("Mentor with ID " + mentorId + " is already rejected"));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content("{\"reason\": \"" + rejectionReason + "\"}"))
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.message", is("Mentor with ID " + mentorId + " is already rejected")));
  }

  @Test
  @DisplayName("Given missing rejection reason, when rejecting mentor, then returns 400")
  void shouldReturnBadRequestWhenRejectionReasonIsMissing() throws Exception {
    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/1/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", is("reason: Rejection reason is required")));

    verify(mentorshipService, never()).rejectMentor(any(), any());
  }

  @Test
  @DisplayName("Given blank rejection reason, when rejecting mentor, then returns 400")
  void shouldReturnBadRequestWhenRejectionReasonIsBlank() throws Exception {
    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/1/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content("{\"reason\": \" \"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message", is("reason: Rejection reason is required")));

    verify(mentorshipService, never()).rejectMentor(any(), any());
  }

  @Test
  @DisplayName(
      "Given rejection reason exceeds 250 characters, when rejecting mentor, then returns 400")
  void shouldReturnBadRequestWhenRejectionReasonExceeds250Characters() throws Exception {
    String longReason = "a".repeat(251);

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/1/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        java.util.Map.of("reason", longReason))))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath(
                "$.message",
                is("reason: Rejection reason cannot exceed 250 characters")));

    verify(mentorshipService, never()).rejectMentor(any(), any());
  }

  @Test
  @DisplayName("Given non-existent mentor, when reject is called, then returns 404 Not Found")
  void shouldReturnNotFoundWhenRejectingNonExistentMentor() throws Exception {
    Long nonExistentMentorId = 999L;
    String rejectionReason = "Not a good fit at this time";

    when(mentorshipService.rejectMentor(eq(nonExistentMentorId), any()))
        .thenThrow(new MemberNotFoundException(nonExistentMentorId));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + nonExistentMentorId + "/reject")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content("{\"reason\": \"" + rejectionReason + "\"}"))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName(
      "Given mentor with isWomen=true, when creating mentor, then response includes the field")
  void shouldReturnIsWomenFieldWhenCreatingMentor() throws Exception {
    Mentor mentor = createMentorTest("Test Mentor");
    mentor =
        Mentor.mentorBuilder()
            .id(1L)
            .fullName(mentor.getFullName())
            .position(mentor.getPosition())
            .email(mentor.getEmail())
            .slackDisplayName(mentor.getSlackDisplayName())
            .country(mentor.getCountry())
            .city(mentor.getCity())
            .spokenLanguages(mentor.getSpokenLanguages())
            .bio(mentor.getBio())
            .skills(mentor.getSkills())
            .menteeSection(mentor.getMenteeSection())
            .profileStatus(ProfileStatus.PENDING)
            .isWomen(true)
            .build();

    when(mentorshipService.create(any(Mentor.class))).thenReturn(mentor);

    mockMvc
        .perform(postRequest(API_MENTORS, mentor))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.isWomen", is(true)));
  }

  @Test
  @DisplayName(
      "Given mentors exist, when getting all mentors, then response includes isWomen field")
  void shouldIncludeIsWomenFieldWhenGettingAllMentors() throws Exception {
    MentorDto mentorDto1 = createMentorDtoTest(1L, MemberType.MENTOR);
    mentorDto1 =
        MentorDto.mentorDtoBuilder()
            .id(mentorDto1.getId())
            .fullName(mentorDto1.getFullName())
            .position(mentorDto1.getPosition())
            .email(mentorDto1.getEmail())
            .slackDisplayName(mentorDto1.getSlackDisplayName())
            .country(mentorDto1.getCountry())
            .city(mentorDto1.getCity())
            .spokenLanguages(mentorDto1.getSpokenLanguages())
            .bio(mentorDto1.getBio())
            .skills(mentorDto1.getSkills())
            .menteeSection(mentorDto1.getMenteeSection())
            .profileStatus(mentorDto1.getProfileStatus())
            .isWomen(true)
            .build();

    MentorDto mentorDto2 = createMentorDtoTest(2L, MemberType.MENTOR);
    mentorDto2 =
        MentorDto.mentorDtoBuilder()
            .id(mentorDto2.getId())
            .fullName(mentorDto2.getFullName())
            .position(mentorDto2.getPosition())
            .email(mentorDto2.getEmail())
            .slackDisplayName(mentorDto2.getSlackDisplayName())
            .country(mentorDto2.getCountry())
            .city(mentorDto2.getCity())
            .spokenLanguages(mentorDto2.getSpokenLanguages())
            .bio(mentorDto2.getBio())
            .skills(mentorDto2.getSkills())
            .menteeSection(mentorDto2.getMenteeSection())
            .profileStatus(mentorDto2.getProfileStatus())
            .isWomen(false)
            .build();

    when(mentorshipService.getAllMentors()).thenReturn(List.of(mentorDto1, mentorDto2));

    mockMvc
        .perform(getRequest(API_MENTORS).contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].isWomen", is(true)))
        .andExpect(jsonPath("$[1].isWomen", is(false)));
  }

  @Test
  @DisplayName(
      "Given getAllMentors method, when inspecting its annotations,"
          + " then it should require ADMIN, LEADER or MENTORSHIP_ADMIN role")
  void shouldRequireAdminLeaderOrMentorshipAdminRoleOnGetAllMentors() throws NoSuchMethodException {
    var method = MentorController.class.getDeclaredMethod("getAllMentors");
    var annotation = method.getAnnotation(RequiresRole.class);

    assertThat(annotation).isNotNull();
    assertThat(annotation.value())
        .containsExactlyInAnyOrder(RoleType.ADMIN, RoleType.LEADER, RoleType.MENTORSHIP_ADMIN);
  }

  @Test
  @DisplayName(
      "Given POST request with id in body, when creating mentor, then id in body is ignored")
  void shouldIgnoreIdInRequestBodyWhenCreatingMentor() throws Exception {
    var requestWithId = createMentorDtoTest(999L, MemberType.MENTOR);
    var savedMentor = createMentorTest("Jane");

    when(mentorshipService.create(any())).thenReturn(savedMentor);

    mockMvc
        .perform(postRequest(API_MENTORS, requestWithId))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(is(1)));
  }

  @Test
  @DisplayName("Given active mentor, when ban is called, then returns 200 OK with BANNED status")
  void shouldBanMentorAndReturnOk() throws Exception {
    var mentorId = 1L;
    var mentor = createMentorTest("Jane");
    var mentorDto =
        MentorDto.mentorDtoBuilder()
            .id(mentorId)
            .fullName(mentor.getFullName())
            .profileStatus(ProfileStatus.BANNED)
            .build();
    var bannedMentor = createUpdatedMentorTest(mentor, mentorDto);

    when(mentorshipService.banMentor(mentorId)).thenReturn(bannedMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/ban")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.profileStatus", is("BANNED")));
  }

  @Test
  @DisplayName("Given mentor already BANNED, when ban is called, then returns 409 Conflict")
  void shouldReturnConflictWhenBanningAlreadyBannedMentor() throws Exception {
    var mentorId = 1L;
    when(mentorshipService.banMentor(mentorId))
        .thenThrow(new MentorStatusException("Mentor with ID " + mentorId + " is already banned"));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/ban")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName(
      "Given active mentor, when disable is called, then returns 200 OK with DISABLED status")
  void shouldDisableMentorAndReturnOk() throws Exception {
    var mentorId = 1L;
    var mentor = createMentorTest("Jane");
    var mentorDto =
        MentorDto.mentorDtoBuilder()
            .id(mentorId)
            .fullName(mentor.getFullName())
            .profileStatus(ProfileStatus.DISABLED)
            .build();
    var disabledMentor = createUpdatedMentorTest(mentor, mentorDto);

    when(mentorshipService.disableMentor(mentorId)).thenReturn(disabledMentor);

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/disable")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.profileStatus", is("DISABLED")));
  }

  @Test
  @DisplayName("Given non-existent mentor, when disable is called, then returns 404 Not Found")
  void shouldReturnNotFoundWhenDisablingNonExistentMentor() throws Exception {
    var mentorId = 999L;
    when(mentorshipService.disableMentor(mentorId))
        .thenThrow(new MemberNotFoundException(mentorId));

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_MENTORS + "/" + mentorId + "/disable")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isNotFound());
  }
}
