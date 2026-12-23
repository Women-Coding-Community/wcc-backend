package com.wcc.platform.configuration;

import static com.wcc.platform.configuration.CacheConfig.MENTEE_APPLICATIONS;
import static com.wcc.platform.configuration.CacheConfig.MENTORS_AVAILABLE;
import static com.wcc.platform.configuration.CacheConfig.MENTORS_STATUS;
import static com.wcc.platform.configuration.CacheConfig.UNMATCHED_MENTEES;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.cache.annotation.CacheEvict;

/**
 * Evicts every mentorship read cache ({@value CacheConfig#MENTORS_AVAILABLE}, {@value
 * CacheConfig#MENTORS_STATUS}, {@value CacheConfig#UNMATCHED_MENTEES} and {@value
 * CacheConfig#MENTEE_APPLICATIONS}) after the annotated method returns.
 *
 * <p>Apply it to every method that writes member, mentor, mentee, application or match data, so
 * the admin and matching views never serve stale results until the cache TTL expires. Keeping the
 * cache list in one place means a new cache cannot be left out of an eviction, and {@code
 * MentorshipCacheEvictionCoverageTest} fails when a repository write method lacks the annotation.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@CacheEvict(
    cacheNames = {MENTORS_AVAILABLE, MENTORS_STATUS, UNMATCHED_MENTEES, MENTEE_APPLICATIONS},
    allEntries = true)
public @interface EvictMentorshipCaches {}
