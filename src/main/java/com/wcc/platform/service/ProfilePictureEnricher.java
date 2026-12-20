package com.wcc.platform.service;

import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.repository.MemberProfilePictureRepository;
import java.util.Optional;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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

    private Image convertResourceToImage(final Resource resource) {
        return new Image(
            resource.getDriveFileLink(),
            resource.getName().isEmpty() ? "Profile picture" : resource.getName(),
            ImageType.DESKTOP);
    }
}
