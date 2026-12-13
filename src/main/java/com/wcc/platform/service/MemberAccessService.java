package com.wcc.platform.service;

import com.wcc.platform.domain.auth.Permission;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Checks whether a user may act on a member's resources. */
@Service
public class MemberAccessService {

  /** Requires member ownership or the specified permission. */
  public void requireSelfOrPermission(
      final UserAccount.User user, final Long memberId, final Permission permission) {
    if (memberId != null && Objects.equals(user.userAccount().getMemberId(), memberId)) {
      return;
    }
    if (user.getAllPermissions().contains(permission)) {
      return;
    }
    throw new ForbiddenException(
        "Access denied. Must own the member or have permission: " + permission);
  }
}