package com.wcc.platform.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.cms.attributes.CodeLanguage;
import com.wcc.platform.domain.cms.attributes.MentorshipFocusArea;
import com.wcc.platform.domain.cms.attributes.ProficiencyLevel;
import com.wcc.platform.domain.cms.attributes.TechnicalArea;
import com.wcc.platform.domain.cms.pages.mentorship.LongTermMentorship;
import com.wcc.platform.domain.cms.pages.mentorship.MenteeSection;
import com.wcc.platform.domain.cms.pages.mentorship.MentorAppliedFilters;
import com.wcc.platform.domain.cms.pages.mentorship.MentorMonthAvailability;
import com.wcc.platform.domain.cms.pages.mentorship.MentorsPage;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.CycleStatus;
import com.wcc.platform.domain.platform.mentorship.LanguageProficiency;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.domain.platform.mentorship.Skills;
import com.wcc.platform.domain.platform.mentorship.TechnicalAreaProficiency;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.factories.SetupFactories;
import com.wcc.platform.factories.SetupMentorshipPagesFactories;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import java.time.Month;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MentorshipServiceFilteringTest {

  @Mock private MentorRepository mentorRepository;
  @Mock private MemberRepository memberRepository;
  @Mock private MentorshipCycleRepository cycleRepository;
  @Mock private MemberProfilePictureRepository profilePicRepo;
  @Mock private UserProvisionService userProvisionService;
  @Mock private MentorshipNotificationService notificationService;
  @Mock private MentorFeedbackService mentorFeedbackService;
  private MentorshipService service;
  private Mentor mentor1;
  private MentorsPage mentorsPage;

  @BeforeEach
  void setUp() {
    lenient()
        .when(mentorFeedbackService.enrichMentors(any()))
        .thenAnswer(inv -> inv.getArgument(0));
    service =
        spy(
            new MentorshipService(
                mentorRepository,
                memberRepository,
                cycleRepository,
                userProvisionService,
                profilePicRepo,
                notificationService,
                mentorFeedbackService));
    var cycle =
        MentorshipCycleEntity.builder()
            .mentorshipType(MentorshipType.AD_HOC)
            .cycleMonth(Month.MAY)
            .status(CycleStatus.OPEN)
            .build();
    doReturn(cycle).when(service).getCurrentCycle();
    mentorsPage = SetupMentorshipPagesFactories.createMentorPageTest();
    mentor1 =
        buildMentor(
            1L,
            "Alice Smith",
            "London",
            "Acme",
            5,
            List.of(TechnicalArea.BACKEND, TechnicalArea.FRONTEND, TechnicalArea.FRONTEND),
            List.of(CodeLanguage.JAVA, CodeLanguage.PYTHON, CodeLanguage.KOTLIN),
            List.of(
                MentorshipFocusArea.GROW_MID_TO_SENIOR, MentorshipFocusArea.SWITCH_CAREER_TO_IT),
            List.of(MentorshipType.LONG_TERM),
            Month.MAY);
    var mentor2 =
        buildMentor(
            2L,
            "Bob Jones",
            "Paris",
            "Globex",
            1,
            List.of(TechnicalArea.FRONTEND),
            List.of(CodeLanguage.JAVASCRIPT),
            List.of(MentorshipFocusArea.SWITCH_CAREER_TO_IT),
            List.of(MentorshipType.LONG_TERM),
            Month.MARCH);

    when(mentorRepository.getAll()).thenReturn(List.of(mentor1, mentor2));
  }

  @Test
  @DisplayName(
      "Given mentors page search, when all filters are matched, "
          + "then returned only matched mentors")
  void whenApplyAllFiltersInCombinationThenReturnOnlyMatchingMentors() {
    var filters =
        new MentorAppliedFilters(
            "alice",
            List.of(MentorshipType.LONG_TERM),
            3,
            List.of(TechnicalArea.BACKEND),
            List.of(CodeLanguage.JAVA),
            List.of(MentorshipFocusArea.GROW_MID_TO_SENIOR));

    var result = service.getMentorsPage(mentorsPage, filters);

    assertEquals(1, result.mentors().size());
    assertEquals(mentor1.getFullName(), result.mentors().getFirst().getFullName());
  }

  @Test
  @DisplayName(
      "Given mentors page search, when keyword does not match with any mentor, "
          + "then return empty")
  void givenMentorSearchWhenKeywordDoesNotMatchWithAnyMentorThenReturnEmpty() {
    var filters = new MentorAppliedFilters("John", List.of(), 0, List.of(), List.of(), List.of());

    var result = service.getMentorsPage(mentorsPage, filters);

    assertTrue(result.mentors().isEmpty());
  }

  @Test
  @DisplayName(
      "Given mentors page search, when keyword does not match with any mentor, "
          + "then return empty")
  void giveMentorSearchWhenTechnicalAreaDoesNotMatchWithAnyMentorThenReturnEmpty() {
    var filters =
        new MentorAppliedFilters(
            "", List.of(MentorshipType.AD_HOC), 0, List.of(), List.of(), List.of());

    var result = service.getMentorsPage(mentorsPage, filters);

    assertTrue(result.mentors().isEmpty());
  }

  @Test
  @DisplayName(
      "Given an open AD_HOC cycle for MAY with both a LONG_TERM mentor and an AD_HOC mentor "
          + "available only in MARCH, when no filter is applied, "
          + "then both mentors are returned")
  void givenOpenAdHocCycleWhenNoFilterAppliedThenAllMentorsReturned() {
    var longTermMentor =
        buildMentor(
            5L,
            "Eve Black",
            "Berlin",
            "Initech",
            3,
            List.of(TechnicalArea.BACKEND),
            List.of(CodeLanguage.JAVA),
            List.of(MentorshipFocusArea.GROW_MID_TO_SENIOR),
            List.of(MentorshipType.LONG_TERM),
            Month.MAY);
    var marchAdHocMentor =
        buildMentor(
            6L,
            "Frank Hall",
            "Berlin",
            "Initech",
            3,
            List.of(TechnicalArea.BACKEND),
            List.of(CodeLanguage.JAVA),
            List.of(MentorshipFocusArea.GROW_MID_TO_SENIOR),
            List.of(MentorshipType.AD_HOC),
            Month.MARCH);
    when(mentorRepository.getAll()).thenReturn(List.of(longTermMentor, marchAdHocMentor));

    var result = service.getMentorsPage(mentorsPage, null);

    assertEquals(2, result.mentors().size());
    var adHocDto =
        result.mentors().stream()
            .filter(m -> m.getFullName().equals(marchAdHocMentor.getFullName()))
            .findFirst()
            .orElseThrow();
    assertEquals(1, adHocDto.getMenteeSection().adHoc().size());
    assertEquals(Month.MARCH, adHocDto.getMenteeSection().adHoc().getFirst().month());
  }

  @Test
  @DisplayName(
      "Given an AD_HOC cycle for MAY and a mentor whose adHoc availability is in JUNE "
          + "when filtering by AD_HOC type, then that mentor is excluded")
  void givenAdHocCycleIsMayWhenMentorNotAvailableInMayThenExcludedFromResult() {
    var juneMentor =
        buildMentor(
            3L,
            "Carol Wu",
            "Berlin",
            "Initech",
            3,
            List.of(TechnicalArea.BACKEND),
            List.of(CodeLanguage.JAVA),
            List.of(MentorshipFocusArea.GROW_MID_TO_SENIOR),
            List.of(MentorshipType.AD_HOC),
            Month.JUNE);
    when(mentorRepository.getAll()).thenReturn(List.of(juneMentor));

    var filters =
        new MentorAppliedFilters(
            "", List.of(MentorshipType.AD_HOC), 0, List.of(), List.of(), List.of());

    var result = service.getMentorsPage(mentorsPage, filters);

    assertTrue(result.mentors().isEmpty());
  }

  @Test
  @DisplayName(
      "Given an AD_HOC cycle for MAY and a mentor whose adHoc availability includes MAY, "
          + "when filtering by AD_HOC type, then that mentor is included")
  void givenAdHocCycleForMayWhenMentorAvailableInMayThenIncludedInResult() {
    var mentorAvailableInMay =
        buildMentor(
            4L,
            "Dana Lee",
            "Berlin",
            "Initech",
            3,
            List.of(TechnicalArea.BACKEND),
            List.of(CodeLanguage.JAVA),
            List.of(MentorshipFocusArea.GROW_MID_TO_SENIOR),
            List.of(MentorshipType.AD_HOC),
            Month.MAY);
    when(mentorRepository.getAll()).thenReturn(List.of(mentorAvailableInMay));

    var filters =
        new MentorAppliedFilters(
            "", List.of(MentorshipType.AD_HOC), 0, List.of(), List.of(), List.of());

    var result = service.getMentorsPage(mentorsPage, filters);

    assertEquals(1, result.mentors().size());
    assertEquals(mentorAvailableInMay.getFullName(), result.mentors().getFirst().getFullName());
  }

  private Mentor buildMentor(
      final Long mentorId,
      final String name,
      final String city,
      final String company,
      final int years,
      final List<TechnicalArea> areas,
      final List<CodeLanguage> languages,
      final List<MentorshipFocusArea> focus,
      final List<MentorshipType> types,
      final Month availableMonth) {

    final Member base = SetupFactories.createMemberTest(MemberType.MENTOR);

    // Determine long-term and ad-hoc from types
    final LongTermMentorship longTerm =
        types.contains(MentorshipType.LONG_TERM) ? new LongTermMentorship(1, 4) : null;
    final List<MentorMonthAvailability> adHoc =
        types.contains(MentorshipType.AD_HOC)
            ? List.of(new MentorMonthAvailability(availableMonth, 2))
            : List.of();

    return Mentor.mentorBuilder()
        .id(mentorId)
        .fullName(name)
        .position(base.getPosition())
        .email("test" + mentorId + "@wcc.com")
        .slackDisplayName(base.getSlackDisplayName())
        .country(base.getCountry())
        .city(city)
        .companyName(company)
        .images(base.getImages())
        .network(base.getNetwork())
        .profileStatus(ProfileStatus.ACTIVE)
        .bio("Bio for " + name)
        .spokenLanguages(List.of("English"))
        .pronouns(null)
        .pronounCategory(null)
        .skills(
            new Skills(
                years,
                areas.stream()
                    .map(area -> new TechnicalAreaProficiency(area, ProficiencyLevel.BEGINNER))
                    .toList(),
                languages.stream()
                    .map(lang -> new LanguageProficiency(lang, ProficiencyLevel.BEGINNER))
                    .toList(),
                focus))
        .menteeSection(new MenteeSection("ideal", "additional", longTerm, adHoc))
        .build();
  }
}
