package com.wcc.platform.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.RoleType;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MemberAccessServiceTest {

  private final MemberAccessService memberAccessService = new MemberAccessService();

  @Test
  @DisplayName("Given an owner, when checking profile access, then allow the request")
  void shouldAllowProfilePictureWriteWhenCurrentUserOwnsMember() {
    final var user = userWithRole(RoleType.MENTOR);

    assertThatCode(() -> memberAccessService.requireSelfOrPermission(user, 42L, Permission.USER_WRITE))
        .doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Given another member, when a mentor checks profile access, then deny the request")
  void shouldDenyProfilePictureWriteWhenCurrentUserDoesNotOwnMember() {
    final var user = userWithRole(RoleType.MENTOR);

    assertThatThrownBy(() -> memberAccessService.requireSelfOrPermission(user, 84L, Permission.USER_WRITE))
        .isInstanceOf(ForbiddenException.class)
        .hasMessage(AuthService.ACCESS_DENIED_MESSAGE);
  }

  @Test
  @DisplayName("Given write permission, when checking another member's profile, then allow access")
  void shouldAllowProfilePictureWriteWhenUserHasPermission() {
    final var user = userWithRole(RoleType.LEADER);

    assertThatCode(() -> memberAccessService.requireSelfOrPermission(user, 84L, Permission.USER_WRITE))
        .doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Given a missing member ID, when a mentor checks access, then deny the request")
  void shouldDenyAccessForMissingMemberId() {
    final var user = userWithRole(RoleType.MENTOR);

    assertThatThrownBy(() -> memberAccessService.requireSelfOrPermission(user, null, Permission.USER_WRITE))
        .isInstanceOf(ForbiddenException.class);
  }

  private UserAccount.User userWithRole(final RoleType role) {
    final var account = new UserAccount(1, 42L, "user@example.com", "hash", List.of(role), true);
    return new UserAccount.User(account, Member.builder().id(42L).build());
  }
}