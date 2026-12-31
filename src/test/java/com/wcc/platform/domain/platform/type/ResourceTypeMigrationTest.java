package com.wcc.platform.domain.platform.type;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies that a Flyway migration seeds the {@link ResourceType#MENTORSHIP} row in {@code
 * resource_type} with id 9, so uploads of that type satisfy the foreign key.
 */
class ResourceTypeMigrationTest {

  private static final Path MIGRATIONS_DIR = Path.of("src/main/resources/db/migration");

  @Test
  @DisplayName(
      "Given the MENTORSHIP resource type, when scanning the Flyway migrations, "
          + "then a resource_type row with id 9 is seeded")
  void shouldSeedMentorshipResourceTypeInMigrations() throws IOException {
    final String seedRow =
        "("
            + ResourceType.MENTORSHIP.getResourceTypeId()
            + ", '"
            + ResourceType.MENTORSHIP.name()
            + "'";

    final List<String> matches;
    try (Stream<Path> files = Files.list(MIGRATIONS_DIR)) {
      matches =
          files
              .filter(path -> path.getFileName().toString().endsWith(".sql"))
              .filter(path -> readFile(path).contains(seedRow))
              .map(path -> path.getFileName().toString())
              .toList();
    }

    assertThat(matches)
        .withFailMessage(
            "Migrations must seed resource_type row for MENTORSHIP with id 9 but found none")
        .isNotEmpty();
  }

  private static String readFile(final Path path) {
    try {
      return Files.readString(path, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new IllegalStateException("Unable to read migration " + path, e);
    }
  }
}
