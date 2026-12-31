package com.wcc.platform.service;

import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** Service responsible for enriching members with their profile pictures. */
@Slf4j
@Service
@AllArgsConstructor
public class ProfilePictureEnricher {

    private final MemberProfilePictureRepository profilePicRepo;

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public Optional<Image> fetchProfilePicture(final Long memberId) {
        try {
            return profilePicRepo
                .findByMemberId(memberId)
                .map(MemberProfilePicture::getResource)
                .map(this::convertResourceToImage);
        } catch (Exception e) {
            log.warn("Failed to fetch profile picture for member {}: {}", memberId, e.getMessage());
            return Optional.empty();
        }
    }

    public Member enrich(final Member member) {
        final Optional<Image> image = fetchProfilePicture(member.getId());

        if (image.isEmpty()) {
            return member;
        }

        return member.toBuilder()
            .images(List.of(image.get()))
            .build();
    }

    public Mentee enrich(final Mentee mentee) {
        final Optional<Image> image = fetchProfilePicture(mentee.getId());

        if (image.isEmpty()) {
            return mentee;
        }

        return Mentee.menteeBuilder()
            .id(mentee.getId())
            .fullName(mentee.getFullName())
            .position(mentee.getPosition())
            .email(mentee.getEmail())
            .slackDisplayName(mentee.getSlackDisplayName())
            .country(mentee.getCountry())
            .city(mentee.getCity())
            .companyName(mentee.getCompanyName())
            .images(List.of(image.get()))
            .network(mentee.getNetwork())
            .pronouns(mentee.getPronouns())
            .pronounCategory(mentee.getPronounCategory())
            .isWomen(mentee.getIsWomen())
            .profileStatus(mentee.getProfileStatus())
            .spokenLanguages(mentee.getSpokenLanguages())
            .bio(mentee.getBio())
            .skills(mentee.getSkills())
            .availableHsMonth(mentee.getAvailableHsMonth())
            .build();
    }

    private Image convertResourceToImage(final Resource resource) {
        return new Image(
            resource.getDriveFileLink(),
            StringUtils.hasText(resource.getName())
                ? resource.getName()
                : "Profile picture",
            ImageType.DESKTOP);
    }
}
