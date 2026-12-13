package com.wcc.platform.domain.platform.mentorship;

import com.wcc.platform.validation.ValidMentorshipCycleMonth;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;

/**
 * Request payload for creating a mentorship cycle.
 *
 * <p>When {@code maxMenteesPerMentor} is omitted, it defaults to {@link
 * #DEFAULT_MENTEE_CAP}.
 */
public record MentorshipCycleCreateRequest(
    @NotNull @FutureOrPresent Year cycleYear,
    @NotNull @ValidMentorshipCycleMonth Month cycleMonth,
    @NotNull MentorshipType mentorshipType,
    @NotNull @FutureOrPresent LocalDate registrationStartDate,
    @NotNull @FutureOrPresent LocalDate registrationEndDate,
    @NotNull @FutureOrPresent LocalDate cycleStartDate,
    @FutureOrPresent LocalDate cycleEndDate,
    @Min(1) Integer maxMenteesPerMentor,
    String description) {

  /** Mentee cap used when the request does not set one. */
  public static final int DEFAULT_MENTEE_CAP = 5;

  /** Applies the default mentee cap when none is supplied. */
  public MentorshipCycleCreateRequest {
    if (maxMenteesPerMentor == null) {
      maxMenteesPerMentor = DEFAULT_MENTEE_CAP;
    }
  }
}
