package com.wcc.platform.repository.postgres;

import com.wcc.platform.configuration.CacheConfig;
import com.wcc.platform.domain.auth.UserToken;
import com.wcc.platform.repository.UserTokenRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Caching decorator for {@link UserTokenRepository} that sits in front of {@link
 * PostgresUserTokenRepository}. Postgres remains the source of truth; this class keeps an
 * in-process Caffeine cache (keyed by token value) consistent with it so that most token
 * validations on the request hot path (every call through {@code TokenAuthFilter}) avoid a database
 * round-trip.
 *
 * <p>Every write path that changes a token's validity (create, revoke, revoke-all) updates or
 * evicts the corresponding cache entries in the same call, so a revoked or replaced token can never
 * be served as valid from a stale cache entry.
 */
@Primary
@Repository
public class CachingUserTokenRepository implements UserTokenRepository {

  private final PostgresUserTokenRepository delegate;
  private final Cache cache;
  private final Cache unknownTokensCache;

  public CachingUserTokenRepository(
      final PostgresUserTokenRepository delegate, final CacheManager cacheManager) {
    this.delegate = delegate;
    this.cache = cacheManager.getCache(CacheConfig.USER_TOKENS_CACHE);
    this.unknownTokensCache = cacheManager.getCache(CacheConfig.UNKNOWN_TOKENS_CACHE);
  }

  @Override
  public UserToken create(final UserToken token) {
    final UserToken created = delegate.create(token);
    updateCacheAfterCommit(
        () -> {
          unknownTokensCache.evictIfPresent(created.getToken());
          cache.put(created.getToken(), created);
        });
    return created;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Serves from cache when possible, but always re-checks {@code expiresAt} against {@code now}.
   */
  @Override
  public Optional<UserToken> findValidByToken(final String token, final OffsetDateTime now) {
    final UserToken cached = cache.get(token, UserToken.class);
    if (cached != null && !cached.isRevoked() && cached.getExpiresAt().isAfter(now)) {
      return Optional.of(cached);
    }
    if (cached != null && !cached.isRevoked() && !cached.getExpiresAt().isAfter(now)) {
      return Optional.empty();
    }
    if (isUnknownToken(token)) {
      return Optional.empty();
    }

    final Optional<UserToken> fromDb = delegate.findValidByToken(token, now);
    if (fromDb.isPresent()) {
      unknownTokensCache.evictIfPresent(token);
      cache.put(token, fromDb.get());
    } else {
      cache.evictIfPresent(token);
    }
    return fromDb;
  }

  @Override
  public Optional<UserToken> findByToken(final String token) {
    final UserToken cached = cache.get(token, UserToken.class);
    if (cached != null && !cached.isRevoked()) {
      return Optional.of(cached);
    }
    if (isUnknownToken(token)) {
      return Optional.empty();
    }

    final Optional<UserToken> fromDb = delegate.findByToken(token);
    if (fromDb.isPresent()) {
      unknownTokensCache.evictIfPresent(token);
      cache.put(token, fromDb.get());
    } else {
      cache.evictIfPresent(token);
      unknownTokensCache.put(token, Boolean.TRUE);
    }
    return fromDb;
  }

  private boolean isUnknownToken(final String token) {
    return Boolean.TRUE.equals(unknownTokensCache.get(token, Boolean.class));
  }

  @Override
  public void revoke(final String token) {
    delegate.revoke(token);
    updateCacheAfterCommit(
        () -> {
          cache.evictIfPresent(token);
          unknownTokensCache.put(token, Boolean.TRUE);
        });
  }

  @Override
  public void purgeExpired(final OffsetDateTime now) {
    delegate.purgeExpired(now);
  }

  @Override
  public List<String> revokeAllForUser(final Integer userId) {
    final List<String> revokedTokens = delegate.revokeAllForUser(userId);
    updateCacheAfterCommit(
        () ->
            revokedTokens.forEach(
                token -> {
                  cache.evictIfPresent(token);
                  unknownTokensCache.put(token, Boolean.TRUE);
                }));
    return revokedTokens;
  }

  private void updateCacheAfterCommit(final Runnable update) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      update.run();
      return;
    }

    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            update.run();
          }
        });
  }

  @Override
  public void lockUser(final Integer userId) {
    delegate.lockUser(userId);
  }
}
