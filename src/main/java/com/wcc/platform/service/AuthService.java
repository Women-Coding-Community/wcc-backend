package com.wcc.platform.service;

import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.auth.UserToken;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.exceptions.UnauthorizedException;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.member.MemberDto;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.UserAccountRepository;
import com.wcc.platform.repository.UserTokenRepository;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Service class for handling authentication-related operations. Provides methods for user
 * authentication, token management, and member retrieval.
 */
@Service
@SuppressWarnings("PMD.TooManyMethods")
public class AuthService {

  public static final String SESSION_EXPIRED_ATTRIBUTE = "auth.sessionExpired";

  private static final String SESSION_EXPIRED_MESSAGE = "Session expired. Please log in again.";
  private static final SecureRandom RANDOM = new SecureRandom();

  /**
   * Roles that a non-ADMIN caller (e.g. MENTORSHIP_ADMIN) is permitted to assign. Any role outside
   * this set contains permissions beyond what those callers hold, so granting it would be a
   * privilege-escalation path.
   */
  private static final Set<RoleType> ASSIGNABLE_ROLES =
      EnumSet.of(RoleType.MENTOR, RoleType.MENTEE, RoleType.CONTRIBUTOR, RoleType.VIEWER);

  private final UserAccountRepository userAccountRepository;
  private final UserTokenRepository userTokenRepository;
  private final MemberRepository memberRepository;
  private final PasswordEncoder passwordEncoder;

  /**
   * Hash verified against when no enabled account matches the email, so that the login response
   * time does not reveal whether the account exists or is enabled.
   */
  private final String dummyHash;

  @Value("${security.token.ttl-minutes}")
  private int tokenTtlMinutes;

  /**
   * Creates the service and precomputes the dummy hash used to equalize login timing.
   *
   * @param userAccountRepository repository for user accounts
   * @param userTokenRepository repository for issued tokens
   * @param memberRepository repository for members
   * @param passwordEncoder encoder used to hash and verify passwords
   */
  public AuthService(
      final UserAccountRepository userAccountRepository,
      final UserTokenRepository userTokenRepository,
      final MemberRepository memberRepository,
      final PasswordEncoder passwordEncoder) {
    this.userAccountRepository = userAccountRepository;
    this.userTokenRepository = userTokenRepository;
    this.memberRepository = memberRepository;
    this.passwordEncoder = passwordEncoder;
    this.dummyHash = passwordEncoder.encode(generateToken());
  }

  public Optional<UserAccount> findUserByEmail(final String email) {
    return userAccountRepository.findByEmail(email.toLowerCase(Locale.ENGLISH));
  }

  /**
   * Updates the roles assigned to an existing user account, fully replacing existing roles. Callers
   * may not modify their own roles. Non-ADMIN callers may only assign roles from the {@link
   * #ASSIGNABLE_ROLES} allowlist and cannot target accounts with elevated roles.
   *
   * @param userId the ID of the user account to update
   * @param roles the new roles to assign
   * @return the updated {@link UserAccount}
   * @throws MemberNotFoundException if no user account exists with the given ID
   * @throws ForbiddenException if the caller modifies their own roles, targets an elevated account,
   *     or assigns a role outside the permitted set
   */
  @Transactional
  public UserAccount updateUserRoles(final Integer userId, final List<RoleType> roles) {
    final UserAccount userAccount =
        userAccountRepository
            .findById(userId)
            .orElseThrow(() -> new MemberNotFoundException("User not found with id: " + userId));

    final UserAccount.User caller = getCurrentUser();
    if (Objects.equals(caller.userAccount().getId(), userId)) {
      throw new ForbiddenException("Users cannot modify their own roles");
    }

    if (!caller.hasAnyRole(RoleType.ADMIN)) {
      final Set<RoleType> elevatedRoles = EnumSet.of(RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN);
      if (userAccount.getRoles() != null
          && userAccount.getRoles().stream().anyMatch(elevatedRoles::contains)) {
        throw new ForbiddenException("Only admins can modify accounts with elevated roles");
      }
      if (!ASSIGNABLE_ROLES.containsAll(roles)) {
        throw new ForbiddenException(
            "Role assignment is outside the permitted set: " + ASSIGNABLE_ROLES);
      }
    }

    userAccountRepository.updateRole(userId, roles);
    userAccount.setRoles(roles);
    return userAccount;
  }

  /**
   * Retrieves a member's details based on the given member ID.
   *
   * @param memberId the ID of the member to retrieve; must not be null
   * @return a {@code MemberDto} representing the member's details if found, or {@code null} if no
   *     member is found for the provided ID or if {@code memberId} is null
   */
  public MemberDto getMember(final Long memberId) {
    if (memberId == null) {
      return null;
    }

    return memberRepository.findById(memberId).map(Member::toDto).orElse(null);
  }

  /**
   * Authenticates a user based on the provided email and password and issues a token if successful.
   * Only one token is ever active per user: a per-user advisory lock serializes concurrent logins,
   * and any previously issued token is revoked before the new one is created.
   *
   * @param email the email address of the user attempting to authenticate
   * @param password the plaintext password of the user attempting to authenticate
   * @return an {@code Optional<UserToken>} containing the issued token if authentication is
   *     successful, or an empty {@code Optional} if authentication fails
   */
  @Transactional
  public Optional<UserToken> authenticateAndIssueToken(final String email, final String password) {
    final Optional<UserAccount> enabledUser =
        userAccountRepository
            .findByEmail(email.toLowerCase(Locale.ENGLISH))
            .filter(UserAccount::isEnabled);
    if (enabledUser.isEmpty()) {
      passwordEncoder.matches(password, dummyHash);
      return Optional.empty();
    }
    final UserAccount user = enabledUser.get();
    if (!passwordEncoder.matches(password, user.getPasswordHash())) {
      return Optional.empty();
    }

    return Optional.of(generateUserToken(user));
  }

  /**
   * Authenticates a user based on the provided token. Verifies the validity of the token and
   * retrieves the associated user account if the token is valid and not revoked.
   *
   * @param token the authentication token provided by the user
   * @return an {@code Optional<UserAccount>} containing the user account if the token is valid and
   *     associated with an existing user, or an empty {@code Optional} if the token is invalid or
   *     no user account is found
   */
  public Optional<UserAccount> authenticateByToken(final String token) {
    final Optional<UserToken> tokenOpt =
        userTokenRepository.findValidByToken(token, OffsetDateTime.now());
    if (tokenOpt.isEmpty()) {
      return Optional.empty();
    }
    final UserToken retrievedToken = tokenOpt.get();
    return userAccountRepository.findById(retrievedToken.getUserId());
  }

  /**
   * Checks whether the given token belongs to a session that has expired (and was not revoked).
   *
   * @param token the authentication token presented by the client
   * @return {@code true} if the token exists, is not revoked and its expiry is in the past
   */
  public boolean isExpiredToken(final String token) {
    final OffsetDateTime now = OffsetDateTime.now();
    return userTokenRepository
        .findByToken(token)
        .map(stored -> !stored.getExpiresAt().isAfter(now))
        .orElse(false);
  }

  private String generateToken() {
    final byte[] bytes = new byte[48];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private UserToken generateUserToken(final UserAccount user) {
    userTokenRepository.lockUser(user.getId());
    userTokenRepository.revokeAllForUser(user.getId());

    final String token = generateToken();
    final OffsetDateTime now = OffsetDateTime.now();
    final OffsetDateTime expires = now.plusMinutes(tokenTtlMinutes);
    final UserToken userToken =
        UserToken.builder()
            .token(token)
            .userId(user.getId())
            .issuedAt(now)
            .expiresAt(expires)
            .revoked(false)
            .build();
    userTokenRepository.create(userToken);
    return userToken;
  }

  /**
   * Retrieves the complete User (UserAccount + Member) for a given user account ID. This is used
   * for RBAC permission checking.
   *
   * @param userId the ID of the user account
   * @return an {@code Optional<UserAccount.User>} containing the user and member if found
   */
  public Optional<UserAccount.User> getUserWithMember(final Integer userId) {
    if (userId == null) {
      return Optional.empty();
    }

    final Optional<UserAccount> userAccountOpt = userAccountRepository.findById(userId);
    if (userAccountOpt.isEmpty()) {
      return Optional.empty();
    }

    final UserAccount userAccount = userAccountOpt.get();
    if (userAccount.getMemberId() == null) {
      return Optional.empty();
    }

    final Optional<Member> memberOpt = memberRepository.findById(userAccount.getMemberId());
    return memberOpt.map(member -> new UserAccount.User(userAccount, member));
  }

  /**
   * Authenticates a user based on the provided token and returns the complete User (UserAccount +
   * Member). This is the preferred method for RBAC-enabled authentication.
   *
   * @param token the authentication token provided by the user
   * @return an {@code Optional<UserAccount.User>} containing the user and member if the token is
   *     valid and associated with an existing user, or an empty {@code Optional} if the token is
   *     invalid or no user account is found
   */
  public Optional<UserAccount.User> authenticateByTokenWithMember(final String token) {
    final Optional<UserToken> tokenOpt =
        userTokenRepository.findValidByToken(token, OffsetDateTime.now());
    if (tokenOpt.isEmpty()) {
      return Optional.empty();
    }

    final UserToken retrievedToken = tokenOpt.get();
    return getUserWithMember(retrievedToken.getUserId());
  }

  /**
   * Get the current authenticated user with member information from SecurityContext.
   *
   * @return the authenticated User (UserAccount + Member)
   * @throws ForbiddenException if user is not authenticated or principal is invalid
   * @throws UnauthorizedException if the request has an expired session
   */
  public UserAccount.User getCurrentUser() {
    final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

    if (authentication == null || !authentication.isAuthenticated()) {
      throwIfSessionExpiredRequest();
      throw new ForbiddenException("User is not authenticated");
    }

    final Object principal = authentication.getPrincipal();

    if (principal instanceof UserAccount.User) {
      return (UserAccount.User) principal;
    }

    throw new ForbiddenException("Invalid authentication");
  }

  /**
   * Throws when the current request was presented with an expired bearer token.
   *
   * @throws UnauthorizedException if the request's bearer token has expired
   */
  public void throwIfSessionExpiredRequest() {
    final RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
    if (requestAttributes instanceof ServletRequestAttributes servletRequestAttributes
        && Boolean.TRUE.equals(
            servletRequestAttributes
                .getRequest()
                .getAttribute(SESSION_EXPIRED_ATTRIBUTE))) {
      throw new UnauthorizedException(SESSION_EXPIRED_MESSAGE);
    }
  }

  /**
   * Require any of the specified permissions (OR logic).
   *
   * @param permissions the permissions (user needs at least one)
   * @throws ForbiddenException if user doesn't have any of the permissions
   */
  public void requireAnyPermission(final Permission... permissions) {
    final UserAccount.User user = getCurrentUser();
    final Set<Permission> userPermissions = user.getAllPermissions();

    final boolean hasAny = Arrays.stream(permissions).anyMatch(userPermissions::contains);

    if (!hasAny) {
      throw new ForbiddenException(
          String.format("Permission denied. Required any of: %s", Arrays.toString(permissions)));
    }
  }

  /**
   * Require all of the specified permissions (AND logic).
   *
   * @param permissions the permissions (user needs all of them)
   * @throws ForbiddenException if user doesn't have all the permissions
   */
  public void requireAllPermissions(final Permission... permissions) {
    final UserAccount.User user = getCurrentUser();
    final Set<Permission> userPermissions = user.getAllPermissions();

    final boolean hasAll = Arrays.stream(permissions).allMatch(userPermissions::contains);

    if (!hasAll) {
      throw new ForbiddenException(
          String.format("Permission denied. Required all of: %s", Arrays.toString(permissions)));
    }
  }

  /**
   * Grants access if the current user owns the resource (their memberId matches the given memberId)
   * or holds at least one of the specified admin roles. Throws {@link ForbiddenException}
   * otherwise.
   *
   * @param memberId the member ID of the resource being accessed
   * @param adminRoles roles that bypass the ownership requirement
   * @throws ForbiddenException if the user is neither the owner nor holds an admin role
   */
  public void requireSelfOrRoles(final Long memberId, final RoleType... adminRoles) {
    final UserAccount.User currentUser = getCurrentUser();
    if (currentUser.hasAnyRole(adminRoles)) {
      return;
    }
    if (Objects.equals(currentUser.userAccount().getMemberId(), memberId)) {
      return;
    }
    throw new ForbiddenException(
        "Access denied. Must be the resource owner or hold one of: " + Arrays.toString(adminRoles));
  }

  /**
   * Require specific role(s). User needs at least one of the specified roles (from member types or
   * assigned roles).
   *
   * @param allowedRoles the allowed roles (user needs one of them)
   * @throws ForbiddenException if user doesn't have any of the roles
   */
  public void requireRole(final RoleType... allowedRoles) {
    final UserAccount.User user = getCurrentUser();

    if (user.hasAnyRole(allowedRoles)) {
      return;
    }

    throw new ForbiddenException(
        String.format(
            "Role denied. User roles: %s, Required any of: %s",
            user.getAllRoles(), Arrays.toString(allowedRoles)));
  }
}
