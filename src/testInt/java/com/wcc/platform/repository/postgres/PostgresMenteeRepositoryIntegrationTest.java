package com.wcc.platform.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.CycleStatus;
import com.wcc.platform.domain.platform.mentorship.MatchStatus;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipMatch;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.factories.SetupMenteeFactories;
import com.wcc.platform.factories.SetupMentorFactories;
import com.wcc.platform.repository.postgres.mentorship.PostgresMenteeRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorshipCycleRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorshipMatchRepository;
import jakarta.validation.ConstraintViolationException;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Integration tests for PostgresMenteeRepository using Testcontainers Postgres. */
class PostgresMenteeRepositoryIntegrationTest extends DefaultDatabaseSetup
    implements PostgresMenteeTestSetup {

  private Mentee mentee;

  @Autowired private PostgresMenteeRepository repository;
  @Autowired private PostgresMemberRepository memberRepository;
  @Autowired private PostgresMentorRepository mentorRepository;
  @Autowired private PostgresMentorshipCycleRepository cycleRepository;
  @Autowired private PostgresMentorshipMatchRepository matchRepository;

  @BeforeEach
  void setUp() {
    mentee = SetupMenteeFactories.createMenteeTest(15L, "Mentee 15", "mentee15@email.com");
    deleteMentee(mentee, repository, memberRepository);
  }

  @Test
  void testBasicCrud() {
    executeMenteeCrud(mentee, repository, memberRepository);
    assertTrue(memberRepository.findById(mentee.getId()).isEmpty());
  }

  @Test
  void testGetAll() {
    repository.create(mentee);
    assertThat(repository.getAll()).isNotEmpty();
    repository.deleteById(mentee.getId());
    memberRepository.deleteById(mentee.getId());
  }

  @Test
  void notFoundById() {
    assertTrue(repository.findById(999L).isEmpty());
  }

  @Test
  void testCreateInvalidMenteeThrowsException() {
    var invalidMentee =
        Mentee.menteeBuilder()
            .fullName("") // Invalid: @NotBlank
            .email("invalid-email") // Invalid: @Email
            .spokenLanguages(List.of())
            .build();

    assertThrows(ConstraintViolationException.class, () -> repository.create(invalidMentee));
  }

  @Test
  void testUpdateInvalidMenteeThrowsException() {
    repository.create(mentee);
    var invalidMentee =
        Mentee.menteeBuilder()
            .fullName("") // Invalid: @NotBlank
            .email("invalid-email") // Invalid: @Email
            .spokenLanguages(List.of())
            .build();

    assertThrows(
        ConstraintViolationException.class, () -> repository.update(mentee.getId(), invalidMentee));

    repository.deleteById(mentee.getId());
    memberRepository.deleteById(mentee.getId());
  }

  @Test
  void testCreateMenteeWithAvailableHsMonth() {
    var menteeWithHours =
        Mentee.menteeBuilder()
            .fullName("Test Mentee")
            .position("Developer")
            .email("test_hours@email.com")
            .slackDisplayName("@testhours")
            .country(mentee.getCountry())
            .city("Test City")
            .companyName("Test Company")
            .spokenLanguages(List.of("English"))
            .bio("Bio text")
            .skills(mentee.getSkills())
            .profileStatus(mentee.getProfileStatus())
            .availableHsMonth(8)
            .build();

    Mentee created = repository.create(menteeWithHours);

    assertThat(created.getAvailableHsMonth()).isEqualTo(8);

    repository.deleteById(created.getId());
    memberRepository.deleteById(created.getId());
  }

  @Test
  void testUpdateMenteeAvailableHsMonth() {
    Mentee created = repository.create(mentee);
    var updated =
        Mentee.menteeBuilder()
            .id(created.getId())
            .fullName(created.getFullName())
            .position(created.getPosition())
            .email(created.getEmail())
            .slackDisplayName(created.getSlackDisplayName())
            .country(created.getCountry())
            .city(created.getCity())
            .companyName(created.getCompanyName())
            .spokenLanguages(created.getSpokenLanguages())
            .bio(created.getBio())
            .skills(mentee.getSkills())
            .profileStatus(created.getProfileStatus())
            .availableHsMonth(12)
            .build();

    Mentee result = repository.update(created.getId(), updated);

    assertThat(result.getAvailableHsMonth()).isEqualTo(12);

    repository.deleteById(created.getId());
    memberRepository.deleteById(created.getId());
  }

  @Test
  @DisplayName(
      "Given different profile and match statuses, when finding unmatched mentees, then only active unmatched mentees should be returned")
  void shouldReturnOnlyActiveMenteesWithoutAnActiveMatch() {
    final Mentee unmatchedMentee =
        SetupMenteeFactories.createMenteeTest(null, "Unmatched Mentee", "unmatched-query@email.com");
    final Mentee activeMatchedMentee =
        SetupMenteeFactories.createMenteeTest(
            null, "Active Matched Mentee", "active-matched-query@email.com");
    final Mentee completedMatchedMentee =
        SetupMenteeFactories.createMenteeTest(
            null, "Completed Matched Mentee", "completed-matched-query@email.com");
    final Mentee disabledMentee =
        SetupMenteeFactories.createMenteeTest(
            null, "Disabled Mentee", "disabled-query@email.com");
    final List<Mentee> createdMentees = new ArrayList<>();
    Mentor mentor = null;
    MentorshipCycleEntity cycle = null;

    try {
      createdMentees.add(repository.create(unmatchedMentee));
      createdMentees.add(repository.create(activeMatchedMentee));
      createdMentees.add(repository.create(completedMatchedMentee));
      createdMentees.add(repository.create(disabledMentee));
      repository.updateProfileStatus(
          createdMentees.get(3).getId(), ProfileStatus.DISABLED);

      mentor =
          mentorRepository.create(
              SetupMentorFactories.createMentorTest(
                  null, "Unmatched Query Mentor", "unmatched-query-mentor@email.com"));
      cycle =
          cycleRepository.create(
              MentorshipCycleEntity.builder()
                  .cycleYear(Year.of(2097))
                  .mentorshipType(MentorshipType.LONG_TERM)
                  .cycleMonth(Month.APRIL)
                  .registrationStartDate(LocalDate.now().minusDays(1))
                  .registrationEndDate(LocalDate.now().plusDays(10))
                  .cycleStartDate(LocalDate.now().plusDays(15))
                  .status(CycleStatus.OPEN)
                  .maxMenteesPerMentor(3)
                  .description("Unmatched mentee query test")
                  .build());

      matchRepository.create(
          MentorshipMatch.builder()
              .mentorId(mentor.getId())
              .menteeId(createdMentees.get(1).getId())
              .cycleId(cycle.getCycleId())
              .status(MatchStatus.ACTIVE)
              .startDate(LocalDate.now())
              .build());
      matchRepository.create(
          MentorshipMatch.builder()
              .mentorId(mentor.getId())
              .menteeId(createdMentees.get(2).getId())
              .cycleId(cycle.getCycleId())
              .status(MatchStatus.COMPLETED)
              .startDate(LocalDate.now())
              .build());

      assertThat(repository.findUnmatchedMenteesForCycle(cycle.getCycleId()))
          .extracting(Mentee::getId)
          .containsExactlyInAnyOrder(
              createdMentees.get(0).getId(), createdMentees.get(2).getId());
    } finally {
      if (cycle != null) {
        cycleRepository.deleteById(cycle.getCycleId());
      }
      if (mentor != null) {
        mentorRepository.deleteById(mentor.getId());
        memberRepository.deleteById(mentor.getId());
      }
      createdMentees.forEach(
          created -> {
            repository.deleteById(created.getId());
            memberRepository.deleteById(created.getId());
          });
    }
  }
}
