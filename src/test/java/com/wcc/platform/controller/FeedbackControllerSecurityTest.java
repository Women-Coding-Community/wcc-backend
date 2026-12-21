package com.wcc.platform.controller;

import static com.wcc.platform.factories.MockMvcRequestFactory.getRequest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createCommunityGeneralFeedbackDtoTest;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.configuration.SecurityConfig;
import com.wcc.platform.configuration.TestConfig;
import com.wcc.platform.configuration.security.AuthorizationAspect;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.platform.feedback.FeedbackDto;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.FeedbackService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** AOP-enabled WebMvc tests verifying {@code @RequiresRole} enforcement on FeedbackController. */
@ActiveProfiles("test")
@Import({
  SecurityConfig.class,
  TestConfig.class,
  AuthorizationAspect.class,
  FeedbackControllerSecurityTest.AopConfig.class
})
@WebMvcTest(FeedbackController.class)
class FeedbackControllerSecurityTest {

  private static final String API_FEEDBACK = "/api/platform/v1/feedback";
  private static final String API_KEY_HEADER = "X-API-KEY";
  private static final String API_KEY_VALUE = "test-api-key";

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired private MockMvc mockMvc;
  @MockBean private FeedbackService feedbackService;
  @MockBean private AuthService authService;

  @TestConfiguration
  @EnableAspectJAutoProxy
  static class AopConfig {}

  @BeforeEach
  void setUpAspect() {
    doCallRealMethod().when(authService).requireRole(any(RoleType[].class));
  }

  private UserAccount.User userWithRoles(final Long memberId, final RoleType... roles) {
    final UserAccount account = new UserAccount(memberId, "user@wcc.dev", roles);
    final Member member = Member.builder().id(memberId).fullName("Test Member").build();
    return new UserAccount.User(account, member);
  }

  @Test
  @DisplayName("Given MENTEE role, when accessing GET /feedback, then @RequiresRole returns 403")
  void testMenteeDeniedGetAllFeedback() throws Exception {
    when(authService.getCurrentUser()).thenReturn(userWithRoles(7L, RoleType.MENTEE));

    mockMvc
        .perform(getRequest(API_FEEDBACK).contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());

    verifyNoInteractions(feedbackService);
  }

  @Test
  @DisplayName("Given MENTEE role, when accessing GET /received, then @RequiresRole returns 403")
  void testMenteeDeniedReceivedFeedback() throws Exception {
    when(authService.getCurrentUser()).thenReturn(userWithRoles(7L, RoleType.MENTEE));

    mockMvc
        .perform(getRequest(API_FEEDBACK + "/received").contentType(APPLICATION_JSON))
        .andExpect(status().isForbidden());

    verifyNoInteractions(feedbackService);
  }

  @Test
  @DisplayName("Given MENTOR role, when accessing GET /received, then @RequiresRole allows access")
  void testMentorAllowedReceivedFeedback() throws Exception {
    when(authService.getCurrentUser()).thenReturn(userWithRoles(4L, RoleType.MENTOR));
    when(feedbackService.getReceivedMentorFeedback(4L)).thenReturn(List.of());

    mockMvc
        .perform(getRequest(API_FEEDBACK + "/received").contentType(APPLICATION_JSON))
        .andExpect(status().isOk());
  }

  @Test
  @DisplayName("Given MENTEE role, when calling moderation mutations, then @RequiresRole returns 403")
  void testMenteeDeniedModerationMutations() throws Exception {
    when(authService.getCurrentUser()).thenReturn(userWithRoles(7L, RoleType.MENTEE));
    final FeedbackDto dto = createCommunityGeneralFeedbackDtoTest();

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_FEEDBACK + "/1/approve")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_FEEDBACK + "/1/unpublish")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            MockMvcRequestBuilders.patch(API_FEEDBACK + "/1/anonymous-status")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .param("isAnonymous", "false"))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            MockMvcRequestBuilders.put(API_FEEDBACK + "/1")
                .header(API_KEY_HEADER, API_KEY_VALUE)
                .contentType(APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(dto)))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            MockMvcRequestBuilders.delete(API_FEEDBACK + "/1")
                .header(API_KEY_HEADER, API_KEY_VALUE))
        .andExpect(status().isForbidden());

    verifyNoInteractions(feedbackService);
  }
}
