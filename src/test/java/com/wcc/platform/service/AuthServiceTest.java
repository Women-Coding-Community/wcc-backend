package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupUserAccountFactories.createAdminUserTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.auth.UserToken;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.exceptions.UnauthorizedException;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.UserAccountRepository;
import com.wcc.platform.repository.UserTokenRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@SuppressWarnings("PMD.TooManyMethods")
class AuthServiceTest {

  @Mock private UserAccountRepository userAccountRepository;
  @Mock private UserTokenRepository userTokenRepository;
  @Mock private MemberRepository memberRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private SecurityContext securityContext;
  @Mock private Authentication authentication;

  private AuthService authService;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    authService =
        new AuthService(
            userAccountRepository, userTokenRepository, memberRepository, passwordEncoder);
    ReflectionTestUtils.setField(authService, "tokenTtlMinutes", 60);
  }

  // ==================== findUserByEmail Tests ====================

  @Test
  void testFindUserByEmailUserExistsOrNot() {
    var email = "user@example.com";
    UserAccount userAccount = createAdminUserTest();
    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));

    Optional<UserAccount> result = authService.findUserByEmail(email);

    assertTrue(result.isPresent());
    assertEquals(email, result.get().getEmail());
    verify(userAccountRepository).findByEmail(email);

    email = "notfound@example.com";
    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.empty());

    result = authService.findUserByEmail(email);

    assertTrue(result.isEmpty());
  }

  @Test
  void shouldNormalizeMixedCaseEmailToLowercaseWhenFindingUserByEmail() {
    var mixedCaseEmail = "User@Example.COM";
    var normalizedEmail = "user@example.com";
    var userAccount =
        new UserAccount(1, 1L, normalizedEmail, "hash", List.of(RoleType.ADMIN), true);
    when(userAccountRepository.findByEmail(normalizedEmail)).thenReturn(Optional.of(userAccount));

    var result = authService.findUserByEmail(mixedCaseEmail);

    assertThat(result).isPresent();
    verify(userAccountRepository).findByEmail(normalizedEmail);
  }

  // ==================== authenticateAndIssueToken Tests ====================

  @Test
  void testAuthenticateAndIssueTokenValidCredentialsReturnsToken() {
    String email = "user@example.com";
    String password = "password123";
    String passwordHash = "hashed_password";

    UserAccount userAccount =
        new UserAccount(1, 1L, email, passwordHash, List.of(RoleType.ADMIN), true);

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));
    when(passwordEncoder.matches(password, passwordHash)).thenReturn(true);
    when(userTokenRepository.create(any(UserToken.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertTrue(result.isPresent());
    assertEquals(1, result.get().getUserId());
    assertFalse(result.get().isRevoked());
  }

  @Test
  void shouldRevokeAnyExistingTokensBeforeIssuingNewOneOnLogin() {
    String email = "user@example.com";
    String password = "password123";
    String passwordHash = "hashed_password";

    UserAccount userAccount =
        new UserAccount(1, 1L, email, passwordHash, List.of(RoleType.ADMIN), true);

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));
    when(passwordEncoder.matches(password, passwordHash)).thenReturn(true);
    when(userTokenRepository.create(any(UserToken.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    authService.authenticateAndIssueToken(email, password);

    final var inOrder = org.mockito.Mockito.inOrder(userTokenRepository);
    inOrder.verify(userTokenRepository).lockUser(1);
    inOrder.verify(userTokenRepository).revokeAllForUser(1);
    inOrder.verify(userTokenRepository).create(any(UserToken.class));
  }

  @Test
  @DisplayName(
      "Given the email is unknown, when authenticating, then the password is still verified against a dummy hash")
  void shouldVerifyPasswordAgainstDummyHashWhenUserNotFound() {
    String email = "notfound@example.com";
    String password = "password123";

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.empty());

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertThat(result).isEmpty();
    verify(passwordEncoder).matches(eq(password), any());
  }

  @Test
  void testAuthenticateAndIssueTokenUserNotFoundReturnsEmpty() {
    String email = "notfound@example.com";
    String password = "password123";

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.empty());

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertTrue(result.isEmpty());
  }

  @Test
  void testAuthenticateAndIssueTokenUserDisabledReturnsEmpty() {
    String email = "user@example.com";
    String password = "password123";

    UserAccount userAccount = new UserAccount(1, 1L, email, "hash", List.of(RoleType.ADMIN), false);

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertTrue(result.isEmpty());
  }

  @Test
  @DisplayName(
      "Given the account is disabled, when authenticating, then the password is still verified against a dummy hash")
  void shouldVerifyPasswordAgainstDummyHashWhenUserDisabled() {
    String email = "disabled@example.com";
    String password = "password123";

    UserAccount userAccount = new UserAccount(1, 1L, email, "hash", List.of(RoleType.ADMIN), false);

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertThat(result).isEmpty();
    verify(passwordEncoder).matches(eq(password), any());
    verify(passwordEncoder, never()).matches(password, "hash");
  }

  @Test
  void testAuthenticateAndIssueTokenInvalidPasswordReturnsEmpty() {
    String email = "user@example.com";
    String password = "wrongpassword";
    String passwordHash = "hashed_password";

    UserAccount userAccount =
        new UserAccount(1, 1L, email, passwordHash, List.of(RoleType.ADMIN), true);

    when(userAccountRepository.findByEmail(email)).thenReturn(Optional.of(userAccount));
    when(passwordEncoder.matches(password, passwordHash)).thenReturn(false);

    Optional<UserToken> result = authService.authenticateAndIssueToken(email, password);

    assertTrue(result.isEmpty());
  }

  // ==================== authenticateByToken Tests ====================

  @Test
  void testAuthenticateByTokenValidTokenReturnsUserAccount() {
    String token = "valid-token";
    Integer userId = 1;

    UserToken userToken =
        UserToken.builder()
            .token(token)
            .userId(userId)
            .issuedAt(OffsetDateTime.now())
            .expiresAt(OffsetDateTime.now().plusHours(1))
            .revoked(false)
            .build();

    UserAccount userAccount = createAdminUserTest();

    when(userTokenRepository.findValidByToken(eq(token), any(OffsetDateTime.class)))
        .thenReturn(Optional.of(userToken));
    when(userAccountRepository.findById(userId)).thenReturn(Optional.of(userAccount));

    Optional<UserAccount> result = authService.authenticateByToken(token);

    assertTrue(result.isPresent());
    assertEquals("user@example.com", result.get().getEmail());
  }

  @Test
  void testAuthenticateByTokenInvalidTokenReturnsEmpty() {
    String token = "invalid-token";

    when(userTokenRepository.findValidByToken(eq(token), any(OffsetDateTime.class)))
        .thenReturn(Optional.empty());

    Optional<UserAccount> result = authService.authenticateByToken(token);

    assertTrue(result.isEmpty());
  }

  @Test
  void testAuthenticateByTokenUserNotFoundReturnsEmpty() {
    String token = "valid-token";
    Integer userId = 999;

    UserToken userToken =
        UserToken.builder()
            .token(token)
            .userId(userId)
            .issuedAt(OffsetDateTime.now())
            .expiresAt(OffsetDateTime.now().plusHours(1))
            .revoked(false)
            .build();

    when(userTokenRepository.findValidByToken(eq(token), any(OffsetDateTime.class)))
        .thenReturn(Optional.of(userToken));
    when(userAccountRepository.findById(userId)).thenReturn(Optional.empty());

    Optional<UserAccount> result = authService.authenticateByToken(token);

    assertTrue(result.isEmpty());
  }

  // ==================== getCurrentUser Tests ====================

  @Test
  void testGetCurrentUserValidAuthenticationIfNotException() {
    var memberId = 1L;

    UserAccount userAccount = createAdminUserTest();

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    UserAccount.User result = authService.getCurrentUser();

    assertEquals("user@example.com", result.userAccount().getEmail());

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(null);

    assertThrows(ForbiddenException.class, authService::getCurrentUser);
  }

  @Test
  void testGetCurrentUserInvalidPrincipalThrowsForbiddenException() {
    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn("invalid-principal");

    assertThrows(ForbiddenException.class, authService::getCurrentUser);
  }

  @Test
  @DisplayName(
      "Given an expired session request, when getting the current user, then unauthorized is "
          + "thrown with a session-expired message")
  void shouldThrowUnauthorizedExceptionForExpiredSessionWhenGettingCurrentUser() {
    SecurityContextHolder.clearContext();
    final MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(SessionExpiry.ATTRIBUTE, Boolean.TRUE);
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    try {
      final UnauthorizedException exception =
          assertThrows(UnauthorizedException.class, authService::getCurrentUser);
      assertThat(exception).hasMessage("Session expired. Please log in again.");
    } finally {
      RequestContextHolder.resetRequestAttributes();
      SecurityContextHolder.clearContext();
    }
  }

  @Test
  void testRequireAnyPermissionUserLacksPermissionForbiddenException() {
    Integer userId = 1;
    Long memberId = 1L;

    UserAccount userAccount =
        new UserAccount(
            userId, memberId, "user@example.com", "passwordHash", List.of(RoleType.VIEWER), true);

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    assertThatThrownBy(() -> authService.requireAnyPermission(Permission.MENTOR_APPROVE))
        .isInstanceOf(ForbiddenException.class)
        .hasMessage(AuthService.ACCESS_DENIED_MESSAGE);
  }

  // ==================== requireAllPermissions Tests ====================

  @Test
  void testRequireAllPermissionsUserHasAllPermissions() {
    Long memberId = 1L;

    UserAccount userAccount = createAdminUserTest();

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    authService.requireAllPermissions(Permission.MENTOR_APPROVE, Permission.MENTEE_APPROVE);
  }

  // ==================== requireRole Tests ====================

  @Test
  void testRequireRoleUserHasRequiredRole() {
    Long memberId = 1L;

    UserAccount userAccount = createAdminUserTest();

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    authService.requireRole(RoleType.ADMIN);
  }

  @Test
  void testRequireRoleUserLacksRequiredRoleForbiddenException() {
    Integer userId = 1;
    Long memberId = 1L;

    UserAccount userAccount =
        new UserAccount(
            userId, memberId, "user@example.com", "passwordHash", List.of(RoleType.VIEWER), true);

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    assertThatThrownBy(() -> authService.requireRole(RoleType.ADMIN))
        .isInstanceOf(ForbiddenException.class)
        .hasMessage(AuthService.ACCESS_DENIED_MESSAGE)
        .message()
        .doesNotContain(RoleType.VIEWER.getDescription(), RoleType.ADMIN.getDescription());
  }

  @Test
  void testRequireRoleUserHasAnyOfMultipleRoles() {
    Integer userId = 1;
    Long memberId = 1L;

    UserAccount userAccount =
        new UserAccount(
            userId, memberId, "user@example.com", "passwordHash", List.of(RoleType.MENTOR), true);

    Member member = Member.builder().id(memberId).fullName("John Doe").build();
    UserAccount.User user = new UserAccount.User(userAccount, member);

    SecurityContextHolder.setContext(securityContext);
    when(securityContext.getAuthentication()).thenReturn(authentication);
    when(authentication.isAuthenticated()).thenReturn(true);
    when(authentication.getPrincipal()).thenReturn(user);

    authService.requireRole(RoleType.ADMIN, RoleType.MENTOR);
  }
}
