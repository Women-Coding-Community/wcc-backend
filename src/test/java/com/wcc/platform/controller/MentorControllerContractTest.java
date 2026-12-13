package com.wcc.platform.controller;

import static com.wcc.platform.factories.MockMvcRequestFactory.getRequest;
import static com.wcc.platform.factories.MockMvcRequestFactory.postRequest;
import static com.wcc.platform.factories.SetupMentorFactories.createMentorDtoTest;
import static com.wcc.platform.factories.SetupMentorFactories.createMentorTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wcc.platform.configuration.SecurityConfig;
import com.wcc.platform.configuration.TestConfig;
import com.wcc.platform.configuration.security.RequiresRole;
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

/** Unit tests for the MentorController endpoint contract. */
@ActiveProfiles("test")
@Import({SecurityConfig.class, TestConfig.class})
@WebMvcTest(MentorController.class)
class MentorControllerContractTest {

  private static final String API_MENTORS = "/api/platform/v1/mentors";

  @Autowired private MockMvc mockMvc;
  @MockitoBean private MentorshipService mentorshipService;
  @MockitoBean private AuthService authService;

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
}
