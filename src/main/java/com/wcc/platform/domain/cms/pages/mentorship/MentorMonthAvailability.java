package com.wcc.platform.domain.cms.pages.mentorship;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Month;

/**
 * Availability of the mentor per month.
 *
 * @param month which months eg: MAY, JUNE (required)
 * @param hours number of hours available eg: 2 (required and must be greater than 0)
 */
public record MentorMonthAvailability(
    @NotNull(message = "month is required") Month month,
    @NotNull(message = "hours is required")
        @Min(value = 1, message = "hours must be greater than 0")
        Integer hours) {}
