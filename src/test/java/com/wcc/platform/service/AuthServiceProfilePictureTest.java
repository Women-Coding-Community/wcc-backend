
package com.wcc.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.member.MemberDto;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceProfilePictureTest {

    @Mock private MemberService memberService;
    @Mock private PasswordEncoder passwordEncoder;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(null, null, memberService, passwordEncoder);
    }

    @Test
    @DisplayName("Should return member DTO with enriched profile picture")
    void shouldReturnMemberWithProfilePicture() {
        Long memberId = 1L;
        Image image =
            new Image(
                "https://example.com/profile.jpg",
                "Profile picture",
                ImageType.DESKTOP);

        Member member =
            Member.builder()
                .id(memberId)
                .fullName("John Doe")
                .images(List.of(image))
                .build();

        when(memberService.getMemberWithProfilePicture(memberId))
            .thenReturn(Optional.of(member));

        MemberDto result = authService.getMember(memberId);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(memberId);
        assertThat(result.getImages()).containsExactly(image);

        verify(memberService).getMemberWithProfilePicture(memberId);
    }
}
