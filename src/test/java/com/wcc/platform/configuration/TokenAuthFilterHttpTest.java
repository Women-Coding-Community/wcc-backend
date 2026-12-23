package com.wcc.platform.configuration;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wcc.platform.domain.auth.UserToken;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.UserAccountRepository;
import com.wcc.platform.repository.UserTokenRepository;
import com.wcc.platform.service.AuthService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP-level tests for {@link TokenAuthFilter}, running the filter in front of a stub controller so
 * the response written for an expired Bearer token is verified end to end.
 */
class TokenAuthFilterHttpTest {

  private static final String EXPIRED_TOKEN = "expiredToken123";

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    final UserTokenRepository userTokenRepository = mock(UserTokenRepository.class);
    final OffsetDateTime now = OffsetDateTime.now();
    when(userTokenRepository.findByToken(EXPIRED_TOKEN))
        .thenReturn(
            Optional.of(
                UserToken.builder()
                    .token(EXPIRED_TOKEN)
                    .userId(1)
                    .issuedAt(now.minusHours(1))
                    .expiresAt(now.minusMinutes(1))
                    .revoked(false)
                    .build()));
    final AuthService authService =
        new AuthService(
            mock(UserAccountRepository.class),
            userTokenRepository,
            mock(MemberRepository.class),
            mock(PasswordEncoder.class));
    mockMvc =
        MockMvcBuilders.standaloneSetup(new StubController(authService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .addFilters(new TokenAuthFilter(authService))
            .build();
  }

  @Test
  @DisplayName(
      "Given expired Bearer token on an authentication-required endpoint, when requested, then "
          + "401 with session-expired body is returned")
  void shouldReturnSessionExpiredBodyForProtectedEndpoint() throws Exception {
    mockMvc
        .perform(
            get("/api/platform/v1/protected")
                .header("Authorization", "Bearer " + EXPIRED_TOKEN)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isUnauthorized())
        .andExpect(content().string(containsString("\"status\":401")))
        .andExpect(
            content()
                .string(containsString("\"message\":\"Session expired. Please log in again.\"")));
  }

  @Test
  @DisplayName(
      "Given an expired Bearer token and anonymous authentication, when requested, then "
          + "401 with session-expired body is returned")
  void shouldReturnSessionExpiredBodyWithAnonymousAuthentication() throws Exception {
    final var anonymousAuthentication =
        new AnonymousAuthenticationToken(
            "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
    SecurityContextHolder.getContext().setAuthentication(anonymousAuthentication);

    try {
      mockMvc
          .perform(
              get("/api/platform/v1/protected")
                  .header("Authorization", "Bearer " + EXPIRED_TOKEN)
                  .accept(MediaType.APPLICATION_JSON))
          .andExpect(status().isUnauthorized())
          .andExpect(content().string(containsString("\"status\":401")))
          .andExpect(
              content()
                  .string(
                      containsString("\"message\":\"Session expired. Please log in again.\"")));
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  @DisplayName(
      "Given expired Bearer token on a public platform endpoint, when requested, then the request "
          + "is served normally")
  void shouldServePublicPlatformEndpointWhenBearerTokenIsExpired() throws Exception {
    mockMvc
        .perform(
            get("/api/platform/v1/members")
                .header("Authorization", "Bearer " + EXPIRED_TOKEN)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(content().string("members"));
  }

  @Test
  @DisplayName(
      "Given expired Bearer token on a public CMS endpoint When requesting it Then the request is"
          + " served normally")
  void shouldServePublicEndpointWhenBearerTokenIsExpired() throws Exception {
    mockMvc
        .perform(
            get("/api/cms/v1/landing")
                .header("Authorization", "Bearer " + EXPIRED_TOKEN)
                .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(content().string("public"));
  }

  @RestController
  static class StubController {

    private final AuthService authService;

    StubController(final AuthService authService) {
      this.authService = authService;
    }

    @GetMapping("/api/platform/v1/protected")
    String protectedEndpoint() {
      authService.getCurrentUser();
      return "protected";
    }

    @GetMapping("/api/platform/v1/members")
    String members() {
      return "members";
    }

    @GetMapping("/api/cms/v1/landing")
    String landing() {
      return "public";
    }
  }
}
