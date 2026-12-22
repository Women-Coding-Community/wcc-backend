package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupMentorFactories.createMentorDtoTest;
import static com.wcc.platform.factories.SetupMentorFactories.createMentorTest;
import static com.wcc.platform.factories.SetupMentorFactories.createUpdatedMentorTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.cms.attributes.PronounCategory;
import com.wcc.platform.domain.cms.pages.mentorship.LongTermMentorship;
import com.wcc.platform.domain.cms.pages.mentorship.MenteeSection;
import com.wcc.platform.domain.cms.pages.mentorship.MentorMonthAvailability;
import com.wcc.platform.domain.exceptions.DuplicatedMemberException;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.MentorStatusException;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.CycleStatus;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycle;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.domain.platform.mentorship.Skills;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import java.time.Month;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.junit.jupiter.MockitoExtension;

@SuppressWarnings({"PMD.TooManyMethods", "PMD.ExcessiveImports"})
@ExtendWith(MockitoExtension.class)
class MentorshipServiceTest {

  @Mock private MentorRepository mentorRepository;
  @Mock private MemberRepository memberRepository;
  @Mock private UserProvisionService userProvisionService;
  @Mock private MemberProfilePictureRepository profilePicRepo;
  @Mock private MentorshipNotificationService notificationService;
  @Mock private MentorshipCycleRepository cycleRepository;
  @Mock private MentorFeedbackService mentorFeedbackService;
  private Mentor mentor;
  private Mentor updatedMentor;
  private MentorDto mentorDto;
  private MentorshipService service;

  public MentorshipServiceTest() {
    super();
  }

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    mentor = createMentorTest();
    mentorDto = createMentorDtoTest(1L, MemberType.DIRECTOR);
    updatedMentor = createUpdatedMentorTest(mentor, mentorDto);
    lenient()
        .when(mentorFeedbackService.enrichMentors(any()))
        .thenAnswer(inv -> inv.getArgument(0));
    lenient()
        .when(mentorFeedbackService.enrichMentor(any()))
        .thenAnswer(inv -> inv.getArgument(0));
    service =
        new MentorshipService(
            mentorRepository,
            memberRepository,
            cycleRepository,
            userProvisionService,
            profilePicRepo,
            notificationService,
            mentorFeedbackService);
  }

  @Test
  @DisplayName(
      "Given mentor with existing ID, when creating mentor with no matching email, then throw DuplicatedMemberException")
  void whenCreateGivenMentorAlreadyExistsThenThrowDuplicatedMemberException() {
    var mentor = mock(Mentor.class);
    when(mentor.getId()).thenReturn(1L);
    when(mentorRepository.findById(1L)).thenReturn(Optional.of(mentor));
    when(mentor.getEmail()).thenReturn("test@test.com");
    when(memberRepository.findByEmail("test@test.com")).thenReturn(Optional.empty());

    assertThrows(DuplicatedMemberException.class, () -> service.create(mentor));
    verify(mentorRepository, never()).create(any());
  }

  void whenCreateGivenMentorDoesNotExistThenCreateMentor() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(mentor.getEmail()).thenReturn("newmentor@test.com");
    when(memberRepository.findByEmail("newmentor@test.com")).thenReturn(Optional.empty());
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty(), Optional.of(mentor));
    when(mentorRepository.create(mentor)).thenReturn(mentor);

    var result = service.create(mentor);

    assertEquals(mentor, result);
    verify(userProvisionService).provisionUserRole(anyLong(), anyString(), eq(RoleType.MENTOR));
    verify(memberRepository).findByEmail("newmentor@test.com");
    verify(mentorRepository).create(mentor);
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and 4+ hours commitment for 1 mentee, when creating,"
          + " then create mentor and return it")
  void testCreateAvailableLongTermMentor() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(1, 4));
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());
    when(mentorRepository.create(mentor)).thenReturn(mentor);

    var result = service.create(mentor);

    assertEquals(mentor, result);
    verify(mentorRepository).create(mentor);
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and zero mentees, when creating, then throw"
          + " IllegalArgumentException instead of ArithmeticException")
  void shouldRejectLongTermMentorWithZeroMentees() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(0, 4));
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());

    assertThrows(IllegalArgumentException.class, () -> service.create(mentor));

    verify(mentorRepository, never()).create(any());
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and null hours, when creating, then throw"
          + " IllegalArgumentException instead of NullPointerException")
  void shouldRejectLongTermMentorWithNullHours() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(1, null));
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());

    var thrown = assertThrows(IllegalArgumentException.class, () -> service.create(mentor));
    assertEquals(
        "Long-term mentorship requires at least 1 mentee and a number of hours.",
        thrown.getMessage());

    verify(mentorRepository, never()).create(any());
  }

  @Test
  @DisplayName(
      "Given mentor with ad-hoc mentorship only, when creating, then create mentor and return it")
  void testCreateAdHocOnlyMentor() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(null);
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());
    when(mentorRepository.create(mentor)).thenReturn(mentor);

    var result = service.create(mentor);

    assertEquals(mentor, result);
    verify(mentorRepository).create(mentor);
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and under 2 hours per mentee, when creating, then throw"
          + " IllegalArgumentException")
  void testCreateUnavailableLongTermMentor() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    // 2 mentees with only 2 total hours = 1 hour per mentee (below minimum)
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(2, 2));
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());

    var expectedMsg = "Long-term mentorship requires at least 2 hours per mentee.";
    var exception = assertThrows(IllegalArgumentException.class, () -> service.create(mentor));
    assertEquals(expectedMsg, exception.getMessage());

    verify(mentorRepository, never()).create(any());
  }

  @Test
  @DisplayName(
      "Given existing member with long-term mentorship under 2 hours per mentee, when registering as mentor, then throw IllegalArgumentException and do not persist")
  void shouldRejectExistingMemberMentorWithInsufficientHours() {
    final var email = "existing@test.com";
    final var mentor = mock(Mentor.class);
    final var menteeSection = mock(MenteeSection.class);
    when(mentor.getEmail()).thenReturn(email);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(3, 3));

    final var existingMember =
        Member.builder().id(999L).email(email).memberTypes(List.of(MemberType.MEMBER)).build();
    when(memberRepository.findByEmail(email)).thenReturn(Optional.of(existingMember));

    final var expectedMsg = "Long-term mentorship requires at least 2 hours per mentee.";
    final var exception = assertThrows(IllegalArgumentException.class, () -> service.create(mentor));
    assertEquals(expectedMsg, exception.getMessage());

    verify(mentorRepository, never()).create(any());
  }

  @Test
  @DisplayName(
      "Given existing member registers as mentor, when mentor is created, then grant the MENTOR role to the member")
  void shouldGrantMentorRoleWhenExistingMemberRegistersAsMentor() {
    final var email = "existing@test.com";
    final var mentor = mock(Mentor.class);
    when(mentor.getEmail()).thenReturn(email);

    final var existingMember =
        Member.builder().id(999L).email(email).memberTypes(List.of(MemberType.MEMBER)).build();
    when(memberRepository.findByEmail(email)).thenReturn(Optional.of(existingMember));
    when(mentorRepository.create(any(Mentor.class))).thenReturn(mock(Mentor.class));

    service.create(mentor);

    verify(userProvisionService).provisionUserRole(999L, email, RoleType.MENTOR);
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and exactly 2 hours per mentee, when creating, then"
          + " create mentor and return it")
  void testCreateLongTermMentorWithMinimumHours() {
    var mentor = mock(Mentor.class);
    var menteeSection = mock(MenteeSection.class);
    when(mentor.getId()).thenReturn(2L);
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(menteeSection.longTerm()).thenReturn(new LongTermMentorship(2, 4));
    when(mentorRepository.findById(2L)).thenReturn(Optional.empty());
    when(mentorRepository.create(mentor)).thenReturn(mentor);

    var result = service.create(mentor);

    assertEquals(mentor, result);
    verify(mentorRepository).create(mentor);
  }

  @Test
  @DisplayName(
      "Given a new mentor with no member types, when registering, then assign the mentor type")
  void shouldAssignMentorTypeWhenRegisteringNewMember() {
    final var mentor = createMentorTest(null, "New Mentor", "newmentor@test.com");
    mentor.setMemberTypes(List.of());
    when(memberRepository.findByEmail(mentor.getEmail())).thenReturn(Optional.empty());
    when(mentorRepository.create(mentor)).thenReturn(mentor);

    service.create(mentor);

    final var mentorCaptor = ArgumentCaptor.forClass(Mentor.class);
    verify(mentorRepository).create(mentorCaptor.capture());
    assertThat(mentorCaptor.getValue().getMemberTypes()).containsExactly(MemberType.MENTOR);
  }

  @Test
  @DisplayName(
      "Given existing member with same email, when re-registering as mentor, then all fields are preserved")
  void shouldPreserveAllFieldsWhenMentorReRegistersWithExistingEmail() {
    var country = mock(com.wcc.platform.domain.cms.attributes.Country.class);
    var skills = mock(Skills.class);
    var menteeSection = mock(MenteeSection.class);
    var mentor = mock(Mentor.class);
    when(mentor.getEmail()).thenReturn("existing@test.com");
    when(mentor.getFullName()).thenReturn("Diana Fox");
    when(mentor.getPosition()).thenReturn("Engineering Manager");
    when(mentor.getSlackDisplayName()).thenReturn("@diana");
    when(mentor.getCountry()).thenReturn(country);
    when(mentor.getCity()).thenReturn("Amsterdam");
    when(mentor.getCompanyName()).thenReturn("CompanyN");
    when(mentor.getImages()).thenReturn(List.of());
    when(mentor.getNetwork()).thenReturn(List.of());
    when(mentor.getPronouns()).thenReturn("she/her");
    when(mentor.getPronounCategory()).thenReturn(PronounCategory.FEMININE);
    when(mentor.getSkills()).thenReturn(skills);
    when(mentor.getSpokenLanguages()).thenReturn(List.of("English"));
    when(mentor.getBio()).thenReturn("Bio");
    when(mentor.getMenteeSection()).thenReturn(menteeSection);
    when(mentor.getFeedbackSection()).thenReturn(null);
    when(mentor.getResources()).thenReturn(null);
    when(mentor.getIsWomen()).thenReturn(true);
    when(mentor.getCalendlyLink()).thenReturn("https://calendly.com/myname");
    when(mentor.getAcceptMale()).thenReturn(true);
    when(mentor.getAcceptPromotion()).thenReturn(false);
    when(mentor.getMeetingLink()).thenReturn("https://google.com/meet/name");

    Member existingMember =
        Member.builder()
            .id(999L)
            .email("existing@test.com")
            .memberTypes(List.of(MemberType.MEMBER))
            .build();
    when(memberRepository.findByEmail("existing@test.com")).thenReturn(Optional.of(existingMember));
    when(mentorRepository.create(any(Mentor.class))).thenReturn(mock(Mentor.class));

    service.create(mentor);

    ArgumentCaptor<Mentor> mentorCaptor = ArgumentCaptor.forClass(Mentor.class);
    verify(memberRepository).findByEmail("existing@test.com");
    verify(mentorRepository).create(mentorCaptor.capture());

    Mentor captured = mentorCaptor.getValue();
    assertThat(captured.getId()).isEqualTo(999L);
    assertThat(captured.getProfileStatus()).isEqualTo(ProfileStatus.PENDING);
    assertThat(captured.getIsWomen()).isTrue();
    assertThat(captured.getPronouns()).isEqualTo("she/her");
    assertThat(captured.getPronounCategory()).isEqualTo(PronounCategory.FEMININE);
    assertThat(captured.getCalendlyLink()).isEqualTo("https://calendly.com/myname");
    assertThat(captured.getAcceptMale()).isTrue();
    assertThat(captured.getAcceptPromotion()).isFalse();
    assertThat(captured.getSkills()).isEqualTo(skills);
    assertThat(captured.getMenteeSection()).isEqualTo(menteeSection);
    assertThat(captured.getMeetingLink()).isEqualTo("https://google.com/meet/name");
  }

  @Test
  @DisplayName(
      "Given existing member with multiple types, when registering as mentor, then preserve all types and add mentor")
  void shouldPreserveMultipleMemberTypesWhenRegisteringAsMentor() {
    final var email = "existing@test.com";
    final var mentor = mock(Mentor.class);
    when(mentor.getEmail()).thenReturn(email);

    final var existingMember =
        Member.builder()
            .id(999L)
            .email(email)
            .memberTypes(List.of(MemberType.MEMBER, MemberType.DIRECTOR))
            .build();
    when(memberRepository.findByEmail(email)).thenReturn(Optional.of(existingMember));
    when(mentorRepository.create(any(Mentor.class))).thenReturn(mock(Mentor.class));

    service.create(mentor);

    final var mentorCaptor = ArgumentCaptor.forClass(Mentor.class);
    verify(mentorRepository).create(mentorCaptor.capture());
    assertThat(mentorCaptor.getValue().getId()).isEqualTo(existingMember.getId());
    assertThat(mentorCaptor.getValue().getMemberTypes())
        .containsExactly(MemberType.MEMBER, MemberType.DIRECTOR, MemberType.MENTOR);
    assertThat(existingMember.getMemberTypes())
        .containsExactly(MemberType.MEMBER, MemberType.DIRECTOR);
  }

  @Test
  @DisplayName(
      "Given existing member already has mentor type, when registering as mentor, then do not add a duplicate")
  void shouldNotDuplicateMentorTypeWhenRegisteringExistingMentor() {
    final var email = "existing@test.com";
    final var mentor = mock(Mentor.class);
    when(mentor.getEmail()).thenReturn(email);

    final var existingMember =
        Member.builder()
            .id(999L)
            .email(email)
            .memberTypes(List.of(MemberType.MEMBER, MemberType.MENTOR))
            .build();
    when(memberRepository.findByEmail(email)).thenReturn(Optional.of(existingMember));
    when(mentorRepository.create(any(Mentor.class))).thenReturn(mock(Mentor.class));

    service.create(mentor);

    final var mentorCaptor = ArgumentCaptor.forClass(Mentor.class);
    verify(mentorRepository).create(mentorCaptor.capture());
    assertThat(mentorCaptor.getValue().getId()).isEqualTo(existingMember.getId());
    assertThat(mentorCaptor.getValue().getMemberTypes())
        .containsExactly(MemberType.MEMBER, MemberType.MENTOR);
    assertThat(existingMember.getMemberTypes())
        .containsExactly(MemberType.MEMBER, MemberType.MENTOR);
  }

  @Test
  @DisplayName(
      "Given existing member has no types, when registering as mentor, then assign mentor type")
  void shouldAssignMentorTypeWhenExistingMemberHasNoTypes() {
    final var email = "existing@test.com";
    final var mentor = mock(Mentor.class);
    when(mentor.getEmail()).thenReturn(email);

    final var existingMember =
        Member.builder().id(999L).email(email).memberTypes(List.of()).build();
    when(memberRepository.findByEmail(email)).thenReturn(Optional.of(existingMember));
    when(mentorRepository.create(any(Mentor.class))).thenReturn(mock(Mentor.class));

    service.create(mentor);

    final var mentorCaptor = ArgumentCaptor.forClass(Mentor.class);
    verify(mentorRepository).create(mentorCaptor.capture());
    assertThat(mentorCaptor.getValue().getId()).isEqualTo(existingMember.getId());
    assertThat(mentorCaptor.getValue().getMemberTypes()).containsExactly(MemberType.MENTOR);
    assertThat(existingMember.getMemberTypes()).isEmpty();
  }

  @Test
  @DisplayName(
      "Given mentor exists, when updating the mentor, then should update mentor attributes and return"
          + " updated mentor")
  void testUpdateMentor() {
    long mentorId = 1L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));
    when(mentorRepository.update(anyLong(), any())).thenReturn(updatedMentor);

    Member result = service.updateMentor(mentorId, mentorDto);

    assertEquals(updatedMentor, result);
    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given mentor does not exist, when updating the mentor, then should throw"
          + " MemberNotFoundException")
  void testUpdateMentorNotFound() {
    long mentorId = 1L;

    when(mentorRepository.findById(mentorId)).thenReturn(Optional.empty());

    assertThrows(MemberNotFoundException.class, () -> service.updateMentor(mentorId, mentorDto));

    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository, never()).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given mentor exists, when updating with mismatched mentor ID, then should throw"
          + " IllegalArgumentException")
  void testUpdateMentorIllegalIdMismatch() {
    long mentorId = 1L;
    MentorDto newMentorDto = createMentorDtoTest(999L, MemberType.DIRECTOR);

    assertThrows(
        IllegalArgumentException.class, () -> service.updateMentor(mentorId, newMentorDto));

    verify(mentorRepository, never()).findById(anyLong());
    verify(mentorRepository, never()).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and 4+ hours per mentee, when updating the mentor,"
          + " then update and return it")
  void testUpdateLongTermMentorAvailableHours() {
    final var updatedMentor =
        createUpdatedMentorTest(
            mentor,
            mentorDto,
            new LongTermMentorship(2, 8), // 4 hours per mentee
            List.of(new MentorMonthAvailability(Month.JANUARY, 2)));
    long mentorId = 1L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));
    when(mentorRepository.update(anyLong(), any())).thenReturn(updatedMentor);
    Member result = service.updateMentor(mentorId, mentorDto);

    assertEquals(updatedMentor, result);
    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given mentor with ad-hoc mentorship only, when updating the mentor, then update and return it")
  void testUpdateAdHocOnlyMentor() {
    final var updatedMentor =
        createUpdatedMentorTest(
            mentor,
            mentorDto,
            null, // No long-term
            List.of(
                new MentorMonthAvailability(Month.JANUARY, 1),
                new MentorMonthAvailability(Month.FEBRUARY, 0)));
    long mentorId = 1L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));
    when(mentorRepository.update(anyLong(), any())).thenReturn(updatedMentor);

    Member result = service.updateMentor(mentorId, mentorDto);

    assertEquals(updatedMentor, result);
    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given pending mentor, when activateMentor is called, then returns"
          + " accepted mentor and sends mentor approval email")
  void testAcceptMentor() {
    long mentorId = 1L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));
    when(mentorRepository.updateProfileStatus(mentorId, ProfileStatus.ACTIVE)).thenReturn(mentor);

    Mentor result = service.activateMentor(mentorId);

    assertEquals(mentor, result);
    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository).updateProfileStatus(mentorId, ProfileStatus.ACTIVE);
    verify(notificationService).sendMentorApprovalEmail(mentor);
  }

  @Test
  @DisplayName(
      "Given mentor that is already ACTIVE, when activateMentor is called,"
          + " then throws MentorStatusException")
  void testAcceptAlreadyRejectedMentorThrowsMentorStatusException() {
    long mentorId = 1L;
    var approvedMentor = mock(Mentor.class);
    when(approvedMentor.getProfileStatus()).thenReturn(ProfileStatus.ACTIVE);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(approvedMentor));

    assertThrows(MentorStatusException.class, () -> service.activateMentor(mentorId));

    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository, never()).updateProfileStatus(anyLong(), any());
    verify(notificationService, never()).sendMentorApprovalEmail(any());
  }

  @Test
  @DisplayName(
      "Given non-existent mentor, when activateMentor is called,"
          + " then throws MemberNotFoundException")
  void testAcceptNonExistentMentorThrowsMemberNotFoundException() {
    long mentorId = 999L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.empty());

    assertThrows(MemberNotFoundException.class, () -> service.activateMentor(mentorId));

    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository, never()).updateProfileStatus(anyLong(), any());
    verify(notificationService, never()).sendMentorApprovalEmail(any());
  }

  @Test
  @DisplayName(
      "Given pending mentor, when rejectMentor is called with a reason,"
          + " then returns rejected mentor and sends rejection email")
  void testRejectMentor() {
    long mentorId = 1L;
    String rejectionReason = "Not a good fit at this time";
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));
    when(mentorRepository.updateToRejected(mentorId, ProfileStatus.REJECTED, rejectionReason))
        .thenReturn(mentor);

    Mentor result = service.rejectMentor(mentorId, rejectionReason);

    assertEquals(mentor, result);
    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository).updateToRejected(mentorId, ProfileStatus.REJECTED, rejectionReason);
    verify(notificationService).sendMentorRejectionEmail(mentor, rejectionReason);
  }

  @Test
  @DisplayName(
      "Given mentor that is already REJECTED, when rejectMentor is called,"
          + " then throws MentorStatusException")
  void testRejectAlreadyRejectedMentorThrowsMentorStatusException() {
    long mentorId = 1L;
    var rejectedMentor = mock(Mentor.class);
    when(rejectedMentor.getProfileStatus()).thenReturn(ProfileStatus.REJECTED);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(rejectedMentor));

    assertThrows(MentorStatusException.class, () -> service.rejectMentor(mentorId, "reason"));

    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository, never()).updateToRejected(anyLong(), any(), anyString());
    verify(notificationService, never()).sendMentorRejectionEmail(any(), anyString());
  }

  @Test
  @DisplayName(
      "Given non-existent mentor, when rejectMentor is called,"
          + " then throws MemberNotFoundException")
  void testRejectNonExistentMentorThrowsMemberNotFoundException() {
    long mentorId = 999L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.empty());

    assertThrows(MemberNotFoundException.class, () -> service.rejectMentor(mentorId, "reason"));

    verify(mentorRepository).findById(mentorId);
    verify(mentorRepository, never()).updateToRejected(anyLong(), any(), anyString());
    verify(notificationService, never()).sendMentorRejectionEmail(any(), anyString());
  }

  @Test
  @DisplayName(
      "Given active and pending mentors with an open cycle, when getAllActiveMentors is called, then only"
          + " active mentors are returned")
  void shouldReturnOnlyActiveMentorsWhenCycleIsOpen() {
    var activeMentor = mock(Mentor.class);
    var pendingMentor = mock(Mentor.class);
    var activeMentorDto = mock(MentorDto.class);
    var openCycle =
        Optional.of(
            MentorshipCycleEntity.builder()
                .mentorshipType(MentorshipType.LONG_TERM)
                .cycleMonth(Month.MARCH)
                .status(CycleStatus.OPEN)
                .build());

    when(activeMentor.getProfileStatus()).thenReturn(ProfileStatus.ACTIVE);
    when(pendingMentor.getProfileStatus()).thenReturn(ProfileStatus.PENDING);
    when(activeMentor.toDto(any(MentorshipCycle.class))).thenReturn(activeMentorDto);
    when(activeMentorDto.getId()).thenReturn(1L);
    when(mentorRepository.getAll()).thenReturn(List.of(activeMentor, pendingMentor));
    when(profilePicRepo.findByMemberId(1L)).thenReturn(Optional.empty());
    when(cycleRepository.findOpenCycle()).thenReturn(openCycle);

    List<MentorDto> result = service.getAllActiveMentors();

    assertThat(result).containsExactly(activeMentorDto);
  }

  @Test
  @DisplayName(
      "Given active and pending mentors with a closed cycle, "
          + "when getAllActiveMentors is called, then only active mentors are returned")
  void shouldReturnOnlyActiveMentorsWhenCycleIsClosed() {
    var activeMentor = mock(Mentor.class);
    var pendingMentor = mock(Mentor.class);
    var activeMentorDto = mock(MentorDto.class);

    when(activeMentor.getProfileStatus()).thenReturn(ProfileStatus.ACTIVE);
    when(pendingMentor.getProfileStatus()).thenReturn(ProfileStatus.PENDING);
    when(activeMentor.toDto()).thenReturn(activeMentorDto);
    when(activeMentorDto.getId()).thenReturn(1L);
    when(mentorRepository.getAll()).thenReturn(List.of(activeMentor, pendingMentor));
    when(profilePicRepo.findByMemberId(1L)).thenReturn(Optional.empty());
    when(cycleRepository.findOpenCycle()).thenReturn(Optional.empty());

    List<MentorDto> result = service.getAllActiveMentors();

    assertThat(result).containsExactly(activeMentorDto);
  }

  @Test
  @DisplayName(
      "Given mentor with long-term mentorship and under 2 hours per mentee, when updating the mentor,"
          + " then throw IllegalArgumentException")
  void testUpdateUnavailableLongTermMentorIllegalArgumentException() {
    long mentorId = 1L;
    // 2 mentees with only 2 total hours = 1 hour per mentee (below minimum)
    MentorDto newMentorDto =
        createMentorDtoTest(
            1L,
            MemberType.DIRECTOR,
            new LongTermMentorship(2, 2),
            List.of(new MentorMonthAvailability(Month.JANUARY, 2)));
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(mentor));

    var expectedMsg = "Long-term mentorship requires at least 2 hours per mentee.";
    var exception =
        assertThrows(
            IllegalArgumentException.class, () -> service.updateMentor(mentorId, newMentorDto));
    assertEquals(expectedMsg, exception.getMessage());

    verify(mentorRepository).findById(anyLong());
    verify(mentorRepository, never()).update(anyLong(), any());
  }

  @Test
  @DisplayName("Given active mentor, when banMentor is called, then returns mentor with BANNED")
  void shouldBanMentor() {
    long mentorId = 1L;
    var activeMentor = mock(Mentor.class);
    var bannedMentor = mock(Mentor.class);
    when(activeMentor.getProfileStatus()).thenReturn(ProfileStatus.ACTIVE);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(activeMentor));
    when(mentorRepository.updateProfileStatus(mentorId, ProfileStatus.BANNED))
        .thenReturn(bannedMentor);

    var result = service.banMentor(mentorId);

    assertEquals(bannedMentor, result);
    verify(mentorRepository).updateProfileStatus(mentorId, ProfileStatus.BANNED);
  }

  @Test
  @DisplayName(
      "Given mentor that is already BANNED, when banMentor is called,"
          + " then throws MentorStatusException")
  void shouldThrowWhenBanningAlreadyBannedMentor() {
    long mentorId = 1L;
    var bannedMentor = mock(Mentor.class);
    when(bannedMentor.getProfileStatus()).thenReturn(ProfileStatus.BANNED);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(bannedMentor));

    var exception =
        assertThrows(MentorStatusException.class, () -> service.banMentor(mentorId));
    assertEquals("Mentor with ID " + mentorId + " is already banned", exception.getMessage());

    verify(mentorRepository, never()).updateProfileStatus(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given non-existent mentor, when banMentor is called, then throws MemberNotFoundException")
  void shouldThrowWhenBanningNonExistentMentor() {
    long mentorId = 999L;
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.empty());

    assertThrows(MemberNotFoundException.class, () -> service.banMentor(mentorId));

    verify(mentorRepository, never()).updateProfileStatus(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given active mentor, when disableMentor is called, then returns mentor with DISABLED")
  void shouldDisableMentor() {
    long mentorId = 1L;
    var activeMentor = mock(Mentor.class);
    var disabledMentor = mock(Mentor.class);
    when(activeMentor.getProfileStatus()).thenReturn(ProfileStatus.ACTIVE);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(activeMentor));
    when(mentorRepository.updateProfileStatus(mentorId, ProfileStatus.DISABLED))
        .thenReturn(disabledMentor);

    var result = service.disableMentor(mentorId);

    assertEquals(disabledMentor, result);
    verify(mentorRepository).updateProfileStatus(mentorId, ProfileStatus.DISABLED);
  }

  @Test
  @DisplayName(
      "Given mentor that is already DISABLED, when disableMentor is called,"
          + " then throws MentorStatusException")
  void shouldThrowWhenDisablingAlreadyDisabledMentor() {
    long mentorId = 1L;
    var disabledMentor = mock(Mentor.class);
    when(disabledMentor.getProfileStatus()).thenReturn(ProfileStatus.DISABLED);
    when(mentorRepository.findById(mentorId)).thenReturn(Optional.of(disabledMentor));

    assertThrows(MentorStatusException.class, () -> service.disableMentor(mentorId));

    verify(mentorRepository, never()).updateProfileStatus(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given cycles in every status, when getting published cycles, then DRAFT and CANCELLED are excluded")
  void shouldReturnPublishedCyclesOnly() {
    var cycles =
        Arrays.stream(CycleStatus.values())
            .map(status -> MentorshipCycleEntity.builder().status(status).build())
            .toList();
    when(cycleRepository.getAll()).thenReturn(cycles);

    assertThat(service.getPublishedCycles())
        .extracting(MentorshipCycleEntity::getStatus)
        .containsExactly(
            CycleStatus.OPEN,
            CycleStatus.CLOSED,
            CycleStatus.IN_PROGRESS,
            CycleStatus.COMPLETED);
  }
}
