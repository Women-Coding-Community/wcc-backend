package com.wcc.platform.configuration;

import static com.wcc.platform.configuration.CacheConfig.MENTEE_APPLICATIONS;
import static com.wcc.platform.configuration.CacheConfig.MENTORS_AVAILABLE;
import static com.wcc.platform.configuration.CacheConfig.MENTORS_STATUS;
import static com.wcc.platform.configuration.CacheConfig.UNMATCHED_MENTEES;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class EvictMentorshipCachesTest {

  private static final List<String> MENTORSHIP_CACHES =
      List.of(
          MENTORS_AVAILABLE,
          MENTORS_STATUS,
          UNMATCHED_MENTEES,
          MENTEE_APPLICATIONS);

  private AnnotationConfigApplicationContext context;
  private CacheManager cacheManager;

  @BeforeEach
  void setUp() {
    context = new AnnotationConfigApplicationContext(TestCacheConfig.class);
    cacheManager = context.getBean(CacheManager.class);
    MENTORSHIP_CACHES.forEach(name -> cacheManager.getCache(name).put("key", "stale"));
  }

  @AfterEach
  void tearDown() {
    context.close();
  }

  @Test
  @DisplayName(
      "Given every mentorship cache holds an entry, when a method annotated with "
          + "@EvictMentorshipCaches runs, then all mentorship caches are cleared")
  void shouldEvictAllMentorshipCaches() {
    context.getBean(MentorshipWriter.class).write();

    MENTORSHIP_CACHES.forEach(
        name -> assertThat(cacheManager.getCache(name).get("key")).as(name).isNull());
  }

  /** Minimal bean whose write method carries the annotation under test. */
  static class MentorshipWriter {
    @EvictMentorshipCaches
    public void write() {
      // no-op: only the eviction side effect matters
    }
  }

  @Configuration
  static class TestCacheConfig extends CacheConfig {

    TestCacheConfig() {
      super(60);
    }

    @Bean
    MentorshipWriter mentorshipWriter() {
      return new MentorshipWriter();
    }
  }
}
