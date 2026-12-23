package com.wcc.platform.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.wcc.platform.configuration.EvictMentorshipCaches;
import com.wcc.platform.repository.postgres.mentorship.PostgresMenteeApplicationRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMenteeRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorshipMatchRepository;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Guards against new write paths that forget to evict the mentorship caches: every public write
 * method of a repository whose data feeds those caches must carry {@link EvictMentorshipCaches}.
 */
class MentorshipCacheEvictionCoverageTest {

  private static final List<String> WRITE_PREFIXES =
      List.of("create", "update", "delete", "save", "insert", "remove", "set");
  private static final List<String> READ_PREFIXES =
      List.of("find", "get", "count", "is", "exists", "lock");

  /** Writes that cannot change any cached mentorship query result. */
  private static final Set<String> EXEMPT = Set.of("PostgresMemberRepository#create");

  @ParameterizedTest
  @ValueSource(
      classes = {
        PostgresMemberRepository.class,
        PostgresMentorRepository.class,
        PostgresMenteeRepository.class,
        PostgresMenteeApplicationRepository.class,
        PostgresMentorshipMatchRepository.class
      })
  @DisplayName(
      "Given a repository backing the mentorship caches, when inspecting its public methods, "
          + "then every write method is annotated with @EvictMentorshipCaches")
  void shouldAnnotateEveryWriteMethodWithEviction(final Class<?> repository) {
    final List<Method> methods = publicMethods(repository).toList();

    assertThat(methods)
        .as("methods with neither a read nor a write prefix must be classified")
        .allMatch(m -> hasPrefix(m, READ_PREFIXES) || hasPrefix(m, WRITE_PREFIXES));
    assertThat(methods)
        .filteredOn(m -> hasPrefix(m, WRITE_PREFIXES))
        .filteredOn(m -> !EXEMPT.contains(repository.getSimpleName() + "#" + m.getName()))
        .allMatch(m -> m.isAnnotationPresent(EvictMentorshipCaches.class));
  }

  private static Stream<Method> publicMethods(final Class<?> type) {
    return Arrays.stream(type.getDeclaredMethods())
        .filter(m -> Modifier.isPublic(m.getModifiers()))
        .filter(m -> !m.isSynthetic() && !m.isBridge());
  }

  private static boolean hasPrefix(final Method method, final List<String> prefixes) {
    return prefixes.stream().anyMatch(method.getName()::startsWith);
  }
}
