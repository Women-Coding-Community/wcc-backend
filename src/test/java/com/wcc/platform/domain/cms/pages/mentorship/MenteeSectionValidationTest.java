package com.wcc.platform.domain.cms.pages.mentorship;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Month;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Validation tests for the ad-hoc availability entries of {@link MenteeSection}. */
class MenteeSectionValidationTest {

  private Validator validator;

  @BeforeEach
  void setUp() {
    final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @Test
  @DisplayName(
      "Given ad-hoc entries with missing values and zero hours, when validating the section, then"
          + " each invalid field is reported with its message")
  void shouldRejectInvalidAdHocEntriesWithFieldMessages() {
    final MenteeSection section =
        new MenteeSection(
            "anyone",
            "",
            null,
            List.of(
                new MentorMonthAvailability(null, 5),
                new MentorMonthAvailability(Month.JUNE, 0),
                new MentorMonthAvailability(Month.JUNE, null)));

    final Set<ConstraintViolation<MenteeSection>> violations = validator.validate(section);

    assertThat(violations)
        .extracting(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
        .containsExactlyInAnyOrder(
            "adHoc[0].month: month is required",
            "adHoc[1].hours: hours must be greater than 0",
            "adHoc[2].hours: hours is required");
  }

  @Test
  @DisplayName(
      "Given valid ad-hoc entries, when validating the section, then no violation is reported")
  void shouldAcceptValidAdHocEntries() {
    final MenteeSection section =
        new MenteeSection(
            "anyone",
            "",
            null,
            List.of(new MentorMonthAvailability(Month.JUNE, 4)));

    final Set<ConstraintViolation<MenteeSection>> violations = validator.validate(section);

    assertThat(violations).isEmpty();
  }
}
