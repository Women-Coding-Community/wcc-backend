package com.wcc.platform.repository;

import com.wcc.platform.domain.auth.UserToken;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface UserTokenRepository {
  UserToken create(UserToken token);

  Optional<UserToken> findValidByToken(String token, OffsetDateTime now);

  /**
   * Finds a non-revoked token regardless of its expiry, so callers can tell an expired session
   * apart from an unknown token.
   *
   * @param token the token value to look up
   * @return the stored token if it exists and is not revoked, otherwise empty
   */
  Optional<UserToken> findByToken(String token);

  void revoke(String token);

  void purgeExpired(OffsetDateTime now);

  /**
   * Revokes all active session tokens for the given user.
   *
   * @param userId the user account ID whose tokens should be revoked
   * @return the token values that were revoked, so callers can evict them from cache.
   */
  List<String> revokeAllForUser(Integer userId);

  void lockUser(Integer userId);
}
