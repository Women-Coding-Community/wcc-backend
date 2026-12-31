
package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupFactories.createMemberTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProfilePictureEnricherTest {

    @Mock private MemberProfilePictureRepository profilePicRepo;

    @InjectMocks private ProfilePictureEnricher enricher;

    private Resource resource;
    private MemberProfilePicture memberProfilePicture;

    @BeforeEach
    void setUp() {
        resource =
            Resource.builder()
                .name("Profile photo")
                .driveFileLink("https://example.com/profile.jpg")
                .build();

        memberProfilePicture =
            MemberProfilePicture.builder()
                .memberId(1L)
                .resourceId(UUID.randomUUID())
                .resource(resource)
                .build();
    }

    @Test
    @DisplayName("Given profile picture exists, when fetching it, then return image")
    void shouldReturnProfilePictureWhenItExists() {
        when(profilePicRepo.findByMemberId(1L))
            .thenReturn(Optional.of(memberProfilePicture));

        Optional<Image> result = enricher.fetchProfilePicture(1L);

        assertThat(result).isPresent();
        assertThat(result.get().path()).isEqualTo(resource.getDriveFileLink());
        assertThat(result.get().alt()).isEqualTo("Profile photo");
        assertThat(result.get().type()).isEqualTo(ImageType.DESKTOP);
    }

    @Test
    @DisplayName("Given profile picture does not exist, when fetching it, then return empty")
    void shouldReturnEmptyWhenProfilePictureDoesNotExist() {
        when(profilePicRepo.findByMemberId(1L)).thenReturn(Optional.empty());

        Optional<Image> result = enricher.fetchProfilePicture(1L);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Given repository throws exception, when fetching picture, then return empty")
    void shouldReturnEmptyWhenRepositoryThrowsException() {
        when(profilePicRepo.findByMemberId(1L))
            .thenThrow(new RuntimeException("Repository error"));

        Optional<Image> result = enricher.fetchProfilePicture(1L);

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Given resource name is null, when fetching picture, then use default alt text")
    void shouldUseDefaultAltWhenResourceNameIsNull() {
        Resource resourceWithoutName =
            Resource.builder()
                .name(null)
                .driveFileLink("https://example.com/profile.jpg")
                .build();

        MemberProfilePicture picture =
            MemberProfilePicture.builder()
                .memberId(1L)
                .resourceId(UUID.randomUUID())
                .resource(resourceWithoutName)
                .build();

        when(profilePicRepo.findByMemberId(1L)).thenReturn(Optional.of(picture));

        Optional<Image> result = enricher.fetchProfilePicture(1L);

        assertThat(result).isPresent();
        assertThat(result.get().alt()).isEqualTo("Profile picture");
    }

    @Test
    @DisplayName("Given resource name is blank, when fetching picture, then use default alt text")
    void shouldUseDefaultAltWhenResourceNameIsBlank() {
        Resource resourceWithoutName =
            Resource.builder()
                .name("  ")
                .driveFileLink("https://example.com/profile.jpg")
                .build();

        MemberProfilePicture picture =
            MemberProfilePicture.builder()
                .memberId(1L)
                .resourceId(UUID.randomUUID())
                .resource(resourceWithoutName)
                .build();

        when(profilePicRepo.findByMemberId(1L)).thenReturn(Optional.of(picture));

        Optional<Image> result = enricher.fetchProfilePicture(1L);

        assertThat(result).isPresent();
        assertThat(result.get().alt()).isEqualTo("Profile picture");
    }

    @Test
    @DisplayName("Given member has profile picture, when enriching, then add image")
    void shouldEnrichMemberWithProfilePicture() {
        Member member = createMemberTest(MemberType.DIRECTOR);

        when(profilePicRepo.findByMemberId(member.getId()))
            .thenReturn(Optional.of(memberProfilePicture));

        Member result = enricher.enrich(member);

        assertThat(result.getImages()).hasSize(1);
        assertThat(result.getImages().getFirst().path())
            .isEqualTo(resource.getDriveFileLink());
        assertThat(result.getImages().getFirst().type()).isEqualTo(ImageType.DESKTOP);
    }

    @Test
    @DisplayName("Given member has no profile picture, when enriching, then return original member")
    void shouldReturnOriginalMemberWhenProfilePictureDoesNotExist() {
        Member member = createMemberTest(MemberType.DIRECTOR);

        when(profilePicRepo.findByMemberId(member.getId()))
            .thenReturn(Optional.empty());

        Member result = enricher.enrich(member);

        assertThat(result).isSameAs(member);
    }

    @Test
    @DisplayName("Given mentee has profile picture, when enriching, then add image")
    void shouldEnrichMenteeWithProfilePicture() {
        Mentee mentee =
            Mentee.menteeBuilder()
                .id(2L)
                .fullName("Test Mentee")
                .email("mentee@example.com")
                .spokenLanguages(List.of("english"))
                .build();

        MemberProfilePicture picture =
            MemberProfilePicture.builder()
                .memberId(mentee.getId())
                .resourceId(UUID.randomUUID())
                .resource(resource)
                .build();

        when(profilePicRepo.findByMemberId(mentee.getId()))
            .thenReturn(Optional.of(picture));

        Mentee result = enricher.enrich(mentee);

        assertThat(result.getImages()).hasSize(1);
        assertThat(result.getImages().getFirst().path())
            .isEqualTo(resource.getDriveFileLink());
        assertThat(result.getImages().getFirst().type()).isEqualTo(ImageType.DESKTOP);
        assertThat(result.getFullName()).isEqualTo(mentee.getFullName());
        assertThat(result.getEmail()).isEqualTo(mentee.getEmail());
    }

    @Test
    @DisplayName("Given mentee has no profile picture, when enriching, then return original mentee")
    void shouldReturnOriginalMenteeWhenProfilePictureDoesNotExist() {
        Mentee mentee =
            Mentee.menteeBuilder()
                .id(2L)
                .fullName("Test Mentee")
                .email("mentee@example.com")
                .spokenLanguages(List.of("english"))
                .build();

        when(profilePicRepo.findByMemberId(mentee.getId()))
            .thenReturn(Optional.empty());

        Mentee result = enricher.enrich(mentee);

        assertThat(result).isSameAs(mentee);
    }
}
