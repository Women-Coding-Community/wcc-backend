package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupMenteeFactories.createMenteeTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.mentorship.ApplicationStatus;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.mentorship.MenteeApplication;
import com.wcc.platform.domain.platform.mentorship.MenteeApplicationDto;
import com.wcc.platform.domain.platform.mentorship.MenteeRegistration;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MenteeApplicationRepository;
import com.wcc.platform.repository.MenteeRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MenteeServiceProfilePictureTest {

    @Mock private MenteeApplicationRepository applicationRepository;
    @Mock private MenteeRepository menteeRepository;
    @Mock private MentorshipCycleRepository cycleRepository;
    @Mock private MemberRepository memberRepository;
    @Mock private MentorRepository mentorRepository;
    @Mock private UserProvisionService userProvisionService;
    @Mock private MentorshipService mentorshipService;
    @Mock private ProfilePictureEnricher profilePicture;
    @Mock private MentorshipNotificationService notificationService;

    private MenteeService menteeService;

    @BeforeEach
    void setUp() {
        menteeService =
            new MenteeService(
                cycleRepository,
                applicationRepository,
                menteeRepository,
                memberRepository,
                mentorRepository,
                userProvisionService,
                mentorshipService,
                profilePicture);
    }

    @Test
    @DisplayName("Should enrich profile pictures when retrieving all mentees")
    void shouldEnrichProfilePicturesWhenGettingAllMentees() {
        Mentee mentee = createMenteeTest(1L, "Test Mentee", "test@wcc.com");

        when(menteeRepository.findByStatus(any())).thenReturn(List.of(mentee));
        when(profilePicture.enrich(mentee)).thenReturn(mentee);

        List<Mentee> result = menteeService.getAllMentees();

        assertThat(result).containsExactly(mentee);
        verify(profilePicture).enrich(mentee);
    }

    @Test
    @DisplayName("Should enrich profile picture when saving registration")
    void shouldEnrichProfilePictureWhenSavingRegistration() {
        Mentee mentee = createMenteeTest(null, "Test Mentee", "test@wcc.com");
        Year currentYear = Year.now();

        MenteeRegistration registration =
            new MenteeRegistration(
                mentee,
                MentorshipType.AD_HOC,
                currentYear,
                List.of(
                    new MenteeApplicationDto(
                        1L, 1, "Test application message", "Test why mentor")));

        MentorshipCycleEntity cycle =
            MentorshipCycleEntity.builder()
                .cycleId(1L)
                .cycleYear(currentYear)
                .mentorshipType(MentorshipType.AD_HOC)
                .status(com.wcc.platform.domain.platform.mentorship.CycleStatus.OPEN)
                .build();

        Member existingMember = Member.builder().id(1L).build();

        when(mentorRepository.findById(1L))
            .thenReturn(Optional.of(Mentor.mentorBuilder().build()));
        when(cycleRepository.findOpenCycle()).thenReturn(Optional.of(cycle));
        when(memberRepository.findByEmail(anyString())).thenReturn(Optional.of(existingMember));
        when(menteeRepository.create(any(Mentee.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        when(menteeRepository.findById(1L))
            .thenReturn(Optional.empty())
            .thenReturn(Optional.of(mentee));
        when(applicationRepository.findByMenteeAndCycle(any(), any())).thenReturn(List.of());
        when(profilePicture.enrich(mentee)).thenReturn(mentee);
        when(mentorshipService.getNotificationService())
            .thenReturn(notificationService);

        Mentee result = menteeService.saveRegistration(registration);

        assertThat(result).isSameAs(mentee);
        verify(userProvisionService).provisionUserRole(
            eq(1L), anyString(), eq(RoleType.MENTEE));
        verify(profilePicture).enrich(mentee);
    }

    @Test
    @DisplayName("Should enrich profile pictures for mentees pending manual match")
    void shouldEnrichProfilePicturesForMenteesPendingManualMatch() {
        Long cycleId = 1L;
        Mentee pendingMentee =
            createMenteeTest(10L, "Pending Mentee", "pending@wcc.com");

        MenteeApplication application =
            MenteeApplication.builder()
                .menteeId(pendingMentee.getId())
                .build();

        when(applicationRepository.findByStatusAndCycle(
            ApplicationStatus.PENDING_MANUAL_MATCH, cycleId))
            .thenReturn(List.of(application));
        when(menteeRepository.findAllById(List.of(pendingMentee.getId())))
            .thenReturn(List.of(pendingMentee));
        when(profilePicture.enrich(pendingMentee)).thenReturn(pendingMentee);

        List<Mentee> result = menteeService.getMenteePendingManualMatch(cycleId);

        assertThat(result).containsExactly(pendingMentee);
        verify(profilePicture).enrich(pendingMentee);
    }
}
