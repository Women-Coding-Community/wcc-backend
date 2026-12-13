package com.wcc.platform.deserializers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.wcc.platform.utils.EventDateTimeFormatter;
import java.io.IOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ZonedDateTimeDeserializerTest {

  private final ZonedDateTimeDeserializer deserializer =
      new ZonedDateTimeDeserializer(EventDateTimeFormatter.create());

  @Mock private JsonParser jsonParser;
  @Mock private DeserializationContext context;

  @Test
  void testDeserializeValid() throws IOException {
    when(jsonParser.getText()).thenReturn("Thu, May 30, 2024, 9:30 PM CEST");

    var response = deserializer.deserialize(jsonParser, context);

    Assertions.assertNotNull(response);
    Assertions.assertEquals("2024-05-30T21:30+02:00[Europe/Paris]", response.toString());
    Assertions.assertEquals(
        ZonedDateTime.of(2024, 5, 30, 21, 30, 0, 0, ZoneId.of("Europe/Paris")), response);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Thu, May 30, 2024",
        "2024-05-30T21:30:00",
        "May 30, 2024, 9:30 PM",
        "30-05-2024 21:30",
        "Fri, May 30, 2024, 9:30 PM CEST"
      })
  void testDeserializeInvalidFormat(final String invalidDate) throws IOException {
    when(jsonParser.getText()).thenReturn(invalidDate);

    assertThrows(DateTimeParseException.class, () -> deserializer.deserialize(jsonParser, context));
  }

  @Test
  @DisplayName(
      "Given a date in British Summer Time, when deserializing, "
          + "then it should be read in the London time zone")
  void shouldReadBritishSummerTimeAsLondon() throws IOException {
    when(jsonParser.getText()).thenReturn("Thu, May 30, 2024, 7:00 PM BST");

    var response = deserializer.deserialize(jsonParser, context);

    assertThat(response)
        .isEqualTo(ZonedDateTime.of(2024, 5, 30, 19, 0, 0, 0, ZoneId.of("Europe/London")));
  }

  @Test
  @DisplayName(
      "Given a date in London time, when it is formatted and read back, "
          + "then it should keep the same zone and instant")
  void shouldRoundTripLondonDates() throws IOException {
    var summer = ZonedDateTime.of(2024, 5, 30, 19, 0, 0, 0, ZoneId.of("Europe/London"));
    when(jsonParser.getText()).thenReturn(summer.format(EventDateTimeFormatter.create()));

    assertThat(deserializer.deserialize(jsonParser, context)).isEqualTo(summer);
  }
}
