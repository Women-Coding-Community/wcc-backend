package com.wcc.platform.domain.cms.pages.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.configuration.ObjectMapperConfig;
import com.wcc.platform.domain.cms.pages.LandingPage;
import com.wcc.platform.domain.platform.Event;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks the default CMS content shipped in {@code src/main/resources/init-data}, which the test
 * classpath shadows with its own fixtures.
 */
class InitDataEventsTest {

  private static final Path INIT_DATA = Path.of("src/main/resources/init-data");
  private static final ObjectMapper MAPPER = new ObjectMapperConfig().objectMapper();

  private static String read(final String fileName) throws IOException {
    return Files.readString(INIT_DATA.resolve(fileName));
  }

  @Test
  @DisplayName(
      "Given the default events page, when it is deserialized, "
          + "then its pagination metadata should match the imported events")
  void shouldHavePaginationMatchingEvents() throws IOException {
    final EventsPage page = MAPPER.readValue(read("eventsPage.json"), EventsPage.class);
    final var pagination = page.metadata().pagination();

    assertThat(page.data().items()).isNotEmpty().hasSize(pagination.totalItems());
    assertThat(pagination.totalPages())
        .isEqualTo((int) Math.ceil((double) pagination.totalItems() / pagination.pageSize()));
    assertThat(page.data().items())
        .allSatisfy(
            event -> {
              assertThat(event.getTitle()).isNotBlank();
              assertThat(event.getEventLink().uri()).isNotBlank();
              assertThat(event.getImages()).isNotEmpty();
              assertThat(event.getEndDate()).isAfter(event.getStartDate());
            });
  }

  @Test
  @DisplayName(
      "Given the default events page, when it is deserialized, "
          + "then UK times should be read in the London time zone")
  void shouldReadUkTimesInLondonTimeZone() throws IOException {
    final EventsPage page = MAPPER.readValue(read("eventsPage.json"), EventsPage.class);

    assertThat(page.data().items())
        .map(Event::getStartDate)
        .extracting(date -> date.getZone().getId())
        .isSubsetOf("Europe/London", "GMT", "UTC", "Europe/Paris")
        .contains("Europe/London");
    assertThat(page.data().items().getFirst().getStartDate().getZone())
        .isNotEqualTo(ZoneId.of("Pacific/Bougainville"));
  }

  @Test
  @DisplayName(
      "Given the default landing page, when it is deserialized, "
          + "then every event should have a speaker and a link")
  void shouldHaveLandingEventsWithSpeakerAndLink() throws IOException {
    final LandingPage page = MAPPER.readValue(read("landingPage.json"), LandingPage.class);

    assertThat(page.getEvents().items())
        .isNotEmpty()
        .allSatisfy(
            event -> {
              assertThat(event.getSpeakerProfile().label()).isNotBlank();
              assertThat(event.getEventLink().uri()).isNotBlank();
            });
  }

  @Test
  @DisplayName(
      "Given the default events page, when it is deserialized, "
          + "then only single-person profiles, with or without a job title, "
          + "should link to LinkedIn")
  void shouldLinkOnlySinglePersonProfilesToLinkedIn() throws IOException {
    final EventsPage page = MAPPER.readValue(read("eventsPage.json"), EventsPage.class);

    final var profiles =
        page.data().items().stream()
            .flatMap(event -> Stream.of(event.getSpeakerProfile(), event.getHostProfile()))
            .filter(profile -> profile != null)
            .toList();
    final var linkedProfiles = profiles.stream().filter(profile -> profile.uri() != null).toList();

    assertThat(linkedProfiles)
        .isNotEmpty()
        .allSatisfy(
            profile -> {
              assertThat(profile.uri()).contains("linkedin.com/in/");
              assertThat(profile.label()).doesNotContain("&", " and ");
              assertThat(profile.label().chars().filter(c -> c == ',').count()).isLessThan(2);
            });
    assertThat(linkedProfiles)
        .anySatisfy(
            profile -> {
              assertThat(profile.label()).isEqualTo("Madhura Chaganty");
              assertThat(profile.uri()).isEqualTo("https://www.linkedin.com/in/madhurachaganty/");
            })
        .anySatisfy(
            profile -> {
              assertThat(profile.label()).isEqualTo("Sonali Goel, Senior/Lead Engineer");
              assertThat(profile.uri())
                  .isEqualTo("https://www.linkedin.com/in/sonali-goel-6b611522/");
            });
    assertThat(profiles)
        .filteredOn(profile -> "Sonika Janagill, Sonali Goel".equals(profile.label()))
        .isNotEmpty()
        .allSatisfy(profile -> assertThat(profile.uri()).isNull());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "eventsPage.json",
        "landingPage.json",
        "footerPage.json",
        "program-club-book.json"
      })
  @DisplayName(
      "Given a default CMS page, when its content is read, "
          + "then it should not link to Meetup or its image host")
  void shouldNotLinkToMeetup(final String fileName) throws IOException {
    assertThat(read(fileName))
        .doesNotContain("meetup.com")
        .doesNotContain("meetupstatic.com")
        .doesNotContain("\"type\": \"meetup\"");
  }
}
