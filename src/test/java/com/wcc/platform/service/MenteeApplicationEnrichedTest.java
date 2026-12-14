package com.wcc.platform.service;

import static com.wcc.platform.utils.MenteeApplicationTestBuilder.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.platform.SocialNetwork;
import com.wcc.platform.domain.platform.SocialNetworkType;
import com.wcc.platform.domain.platform.mentorship.ApplicationStatus;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.mentorship.MenteeApplication;
import com.wcc.platform.domain.platform.mentorship.MenteeApplicationAdminResponse;
import com.wcc.platform.domain.platform.mentorship.MenteeApplicationResponse;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MenteeApplicationRepository;
import com.wcc.platform.repository.MenteeRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import com.wcc.platform.repository.MentorshipMatchRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MenteeApplicationEnrichedTest {

  private static final Long MENTEE_ID = 10L;
  private static final Long MENTOR_ID = 20L;
  private static final Long CYCLE_ID = 1L;

  @Mock private MenteeApplicationRepository applicationRepository;
  @Mock private MentorRepository mentorRepository;
  @Mock private MentorshipMatchRepository matchRepository;
  @Mock private MentorshipCycleRepository cycleRepository;
  @Mock private MenteeRepository menteeRepository;

  @Mock private MemberRepository memberRepository;
  @Mock private MentorshipService mentorshipService;

  @InjectMocks private MenteeWorkflowService service;

  @Test
  @DisplayName(
      "Given mentor has applications, when getting applications, "
          + "then response contains enriched mentee information")
  void shouldReturnEnrichedApplicationsWithMenteeInfo() {
    final MenteeApplication application = pending(1L, MENTEE_ID, 1);
    final Mentee mentee =
        Mentee.menteeBuilder()
            .id(MENTEE_ID)
            .fullName("Jane Doe")
            .bio("A passionate developer")
            .network(
                List.of(
                    new SocialNetwork(
                        SocialNetworkType.LINKEDIN, "https://linkedin.com/in/janedoe")))
            .spokenLanguages(List.of("English"))
            .availableHsMonth(10)
            .build();

    when(applicationRepository.findByMentor(MENTOR_ID)).thenReturn(List.of(application));
    when(menteeRepository.findAllById(List.of(MENTEE_ID))).thenReturn(List.of(mentee));

    final List<MenteeApplicationResponse> result = service.getMentorApplications(MENTOR_ID);

    assertThat(result).hasSize(1);
    final MenteeApplicationResponse response = result.get(0);

    assertThat(response.menteeName()).isEqualTo("Jane Doe");
    assertThat(response.menteeLinkedIn()).isEqualTo("https://linkedin.com/in/janedoe");
    assertThat(response.menteeBio()).isEqualTo("A passionate developer");
    assertThat(response.applicationId()).isEqualTo(1L);
    assertThat(response.menteeId()).isEqualTo(MENTEE_ID);

    assertThat(response.mentee()).isNotNull();
    assertThat(response.mentee().getId()).isEqualTo(MENTEE_ID);
    assertThat(response.mentee().getFullName()).isEqualTo("Jane Doe");
    assertThat(response.mentee().getBio()).isEqualTo("A passionate developer");
  }

  @Test
  @DisplayName(
      "Given mentor has no applications, when getting applications, then empty list is returned")
  void shouldReturnEmptyListWhenMentorHasNoApplications() {
    when(applicationRepository.findByMentor(MENTOR_ID)).thenReturn(List.of());

    final List<MenteeApplicationResponse> result = service.getMentorApplications(MENTOR_ID);

    assertThat(result).isEmpty();
  }

  @Test
  @DisplayName(
      "Given mentee not found in repository, when getting applications, "
          + "then response has null enriched fields")
  void shouldReturnNullEnrichedFieldsWhenMenteeNotFound() {
    final MenteeApplication application = pending(1L, MENTEE_ID, 1);

    when(applicationRepository.findByMentor(MENTOR_ID)).thenReturn(List.of(application));
    when(menteeRepository.findAllById(List.of(MENTEE_ID))).thenReturn(List.of());

    final List<MenteeApplicationResponse> result = service.getMentorApplications(MENTOR_ID);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).menteeName()).isNull();
    assertThat(result.get(0).menteeLinkedIn()).isNull();
    assertThat(result.get(0).menteeBio()).isNull();
    assertThat(result.get(0).mentee()).isNull();
  }

  @Test
  @DisplayName(
      "Given no applications match the statuses, when getting admin applications, "
          + "then empty list is returned without querying mentees")
  void shouldReturnEmptyAdminApplicationsWithoutQueryingMenteesWhenNoneMatch() {
    final List<ApplicationStatus> statuses =
        List.of(ApplicationStatus.PENDING, ApplicationStatus.MENTOR_REVIEWING);
    when(applicationRepository.findByCycleAndStatuses(CYCLE_ID, statuses)).thenReturn(List.of());

    final List<MenteeApplicationAdminResponse> result =
        service.getApplicationsForAdmin(CYCLE_ID, statuses, null);

    assertThat(result).isEmpty();
    verify(menteeRepository, never()).findAllById(anyList());
  }

  @Test
  @DisplayName(
      "Given mentee has no LinkedIn, when getting applications, "
          + "then menteeLinkedIn is null but other fields are populated")
  void shouldReturnNullLinkedInWhenMenteeHasNoLinkedIn() {
    final MenteeApplication application = pending(1L, MENTEE_ID, 1);
    final Mentee mentee =
        Mentee.menteeBuilder()
            .id(MENTEE_ID)
            .fullName("Jane Doe")
            .bio("A passionate developer")
            .network(
                List.of(new SocialNetwork(SocialNetworkType.GITHUB, "https://github.com/janedoe")))
            .spokenLanguages(List.of("English"))
            .availableHsMonth(10)
            .build();

    when(applicationRepository.findByMentor(MENTOR_ID)).thenReturn(List.of(application));
    when(menteeRepository.findAllById(List.of(MENTEE_ID))).thenReturn(List.of(mentee));

    final List<MenteeApplicationResponse> result = service.getMentorApplications(MENTOR_ID);

    assertThat(result).hasSize(1);
    assertThat(result.get(0).menteeName()).isEqualTo("Jane Doe");
    assertThat(result.get(0).menteeLinkedIn()).isNull();
    assertThat(result.get(0).menteeBio()).isEqualTo("A passionate developer");
  }
}
