package com.wcc.platform.domain.cms.pages.programme;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.configuration.ObjectMapperConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks the programme links in the default CMS content shipped in {@code
 * src/main/resources/init-data}, which the test classpath shadows with its own fixtures.
 */
class InitDataProgrammeLinksTest {

  private static final Path INIT_DATA = Path.of("src/main/resources/init-data");
  private static final List<String> PAGES = List.of("landingPage.json", "programmesPage.json");
  private static final ObjectMapper MAPPER = new ObjectMapperConfig().objectMapper();

  @Test
  @DisplayName(
      "Given the default landing and programmes pages, when their programme links are read, "
          + "then every programme link should be an absolute path under /programmes/")
  void shouldUseAbsoluteProgrammePathsInDefaultPages() throws IOException {
    final List<String> invalidLinks = new ArrayList<>();
    for (final String fileName : PAGES) {
      final JsonNode root = MAPPER.readTree(Files.readString(INIT_DATA.resolve(fileName)));
      collectInvalidProgrammeLinks(root, invalidLinks);
    }

    assertThat(invalidLinks).isEmpty();
  }

  private static void collectInvalidProgrammeLinks(
      final JsonNode node, final List<String> invalidLinks) {
    if (node.isObject()) {
      node.fields()
          .forEachRemaining(
              field -> {
                final JsonNode value = field.getValue();
                if ("uri".equals(field.getKey()) && value.isTextual()) {
                  final String uri = value.asText();
                  if (uri.contains("programmes/") && !uri.startsWith("/programmes/")) {
                    invalidLinks.add(uri);
                  }
                } else {
                  collectInvalidProgrammeLinks(value, invalidLinks);
                }
              });
    } else if (node.isArray()) {
      node.forEach(child -> collectInvalidProgrammeLinks(child, invalidLinks));
    }
  }
}
