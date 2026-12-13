package com.wcc.platform.utils;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Set;

/** Formatter for CMS event dates, such as "Thu, May 30, 2024, 7:00 PM BST". */
public final class EventDateTimeFormatter {

  /** Pattern of event dates. */
  public static final String DATE_TIME_FORMAT = "EEE, MMM dd, yyyy, h:mm a z";

  /** Zone preferred when a short zone name such as BST is ambiguous. */
  public static final ZoneId PREFERRED_ZONE = ZoneId.of("Europe/London");

  private EventDateTimeFormatter() {}

  /**
   * Create the formatter used to read and write event dates in the {@link #DATE_TIME_FORMAT}
   * pattern.
   *
   * <p>Short zone names are ambiguous in java.time: on its own, "BST" is read as
   * Pacific/Bougainville. The community is based in London, so ambiguous names resolve to {@link
   * #PREFERRED_ZONE} first, and "BST" keeps its British Summer Time meaning.
   *
   * @return the event date formatter
   */
  public static DateTimeFormatter create() {
    return new DateTimeFormatterBuilder()
        .appendPattern("EEE, MMM dd, yyyy, h:mm a ")
        .appendZoneText(TextStyle.SHORT, Set.of(PREFERRED_ZONE))
        .toFormatter(Locale.ENGLISH);
  }
}
