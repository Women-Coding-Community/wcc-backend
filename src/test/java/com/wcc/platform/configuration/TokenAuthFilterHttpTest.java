package com.wcc.platform.configuration;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.wcc.platform.service.AuthService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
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
    final AuthService authService = mock(AuthService.class);
    when(authService.authenticateByTokenWithMember(EXPIRED_TOKEN)).thenReturn(Optional.empty());
    when(authService.authenticateByToken(EXPIRED_TOKEN)).thenReturn(Optional.empty());
    when(authService.isExpiredToken(EXPIRED_TOKEN)).thenReturn(true);
    mockMvc =
        MockMvcBuilders.standaloneSetup(new StubController())
            .addFilters(new TokenAuthFilter(authService))
            .build();
  }

  @Test
  @DisplayName(
      "Given expired Bearer token on a protected endpoint When requesting it Then 401 with session"
          + " expired body is returned")
  void shouldReturnSessionExpiredBodyForProtectedEndpoint() throws Exception {
    mockMvc
        .perform(
            get("/api/platform/v1/members")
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
