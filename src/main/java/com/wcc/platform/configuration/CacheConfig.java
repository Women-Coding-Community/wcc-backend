package com.wcc.platform.configuration;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Configuration for application-level caching using Caffeine. */
@Configuration
@EnableCaching
public class CacheConfig {

  /** Name of the cache of mentors with capacity in a mentorship cycle. */
  public static final String MENTORS_AVAILABLE = "mentorsAvailable";
  /** Name of the cache of mentors by profile status. */
  public static final String MENTORS_STATUS = "mentorsStatus";
  /** Name of the cache of mentees without an active match in a cycle. */
  public static final String UNMATCHED_MENTEES = "unmatchedMentees";
  /** Name of the cache of mentee applications by cycle and status. */
  public static final String MENTEE_APPLICATIONS = "menteeApplications";

  /** Name of the cache holding the single active {@code UserToken} per user session. */
  public static final String USER_TOKENS_CACHE = "activeUserTokens";
  /** Name of the short-lived cache for unknown or revoked user tokens. */
  public static final String UNKNOWN_TOKENS_CACHE = "unknownUserTokens";

  private static final int USER_TOKENS_MAX_SIZE = 10_000;
  private static final int UNKNOWN_MAX_SIZE = 10_000;

  private final int tokenTtlMinutes;

  public CacheConfig(@Value("${security.token.ttl-minutes}") final int tokenTtlMinutes) {
    this.tokenTtlMinutes = tokenTtlMinutes;
  }

  /**
   * Configures a CacheManager using Caffeine with default settings for mentorship-related data,
   * plus a dedicated {@value #USER_TOKENS_CACHE} cache whose entries expire on the same
   * schedule as {@code security.token.ttl-minutes} so it never outlives the underlying DB rows.
   *
   * @return the configured CacheManager
   */
  @Bean
  public CacheManager cacheManager() {
    final CaffeineCacheManager cacheManager =
        new CaffeineCacheManager(
            MENTORS_AVAILABLE,
            MENTORS_STATUS,
            UNMATCHED_MENTEES,
            MENTEE_APPLICATIONS);
    cacheManager.setCaffeine(
        Caffeine.newBuilder().expireAfterWrite(20, TimeUnit.MINUTES).maximumSize(500));

    cacheManager.registerCustomCache(
        USER_TOKENS_CACHE,
        Caffeine.newBuilder()
            .expireAfterWrite(tokenTtlMinutes, TimeUnit.MINUTES)
            .maximumSize(USER_TOKENS_MAX_SIZE)
            .build());
    cacheManager.registerCustomCache(
        UNKNOWN_TOKENS_CACHE,
        Caffeine.newBuilder()
            .expireAfterWrite(1, TimeUnit.MINUTES)
            .maximumSize(UNKNOWN_MAX_SIZE)
            .build());

    return cacheManager;
  }
}
