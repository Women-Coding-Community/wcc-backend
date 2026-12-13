package com.wcc.platform.controller;

import static com.wcc.platform.factories.SetupMentorFactories.createMentorTest;
import static com.wcc.platform.factories.SetupMentorFactories.createUpdatedMentorTest;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wcc.platform.configuration.SecurityConfig;
import com.wcc.platform.configuration.TestConfig;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.MentorStatusException;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.MentorshipService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Unit tests for mentor status transitions. */
@ActiveProfiles("test")
@Import({SecurityConfig.class, TestConfig.class})
@WebMvcTest(MentorController.class)
class MentorControllerStatusTest {

  private static final String API_MENTORS = "/api/platform/v1/mentors";
  private static final String API_KEY_HEADER = "X-API-KEY";
  private static final String API_KEY_VALUE = "test-api-key";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private MentorshipService mentorshipService;
  @MockitoBean private AuthService authService;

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
  @DisplayName("Given non-existent mentor, when disable is called, then return 404 Not Found")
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
