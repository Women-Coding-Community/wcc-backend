package com.wcc.platform.domain.platform.type;

import static org.assertj.core.api.Assertions.assertThat;

import com.wcc.platform.domain.auth.Permission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoleTypeTest {

  @Test
  @DisplayName(
      "Given the mentorship admin role, when reading its permissions,"
          + " then it can create members but cannot manage user accounts")
  void shouldGrantMemberWriteButNotUserWriteToMentorshipAdmin() {
    assertThat(RoleType.MENTORSHIP_ADMIN.getPermissions())
        .contains(Permission.MEMBER_READ, Permission.MEMBER_WRITE)
        .doesNotContain(Permission.USER_WRITE);
  }

  @Test
  @DisplayName(
      "Given the leader role, when reading its permissions,"
          + " then it can create members and manage user accounts")
  void shouldGrantMemberAndUserWriteToLeader() {
    assertThat(RoleType.LEADER.getPermissions())
        .contains(Permission.MEMBER_WRITE, Permission.USER_WRITE);
  }
}
