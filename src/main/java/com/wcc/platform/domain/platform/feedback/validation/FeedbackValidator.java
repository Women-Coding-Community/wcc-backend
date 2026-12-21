package com.wcc.platform.domain.platform.feedback.validation;

import com.wcc.platform.domain.platform.feedback.FeedbackDto;
import com.wcc.platform.domain.platform.type.FeedbackType;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Validator for FeedbackDto that checks conditional field requirements. */
public class FeedbackValidator implements ConstraintValidator<ValidFeedback, FeedbackDto> {

  @Override
  public boolean isValid(final FeedbackDto dto, final ConstraintValidatorContext context) {
    if (dto == null) {
      return true; // Let @NotNull handle null checks
    }

    context.disableDefaultConstraintViolation();

    final boolean cycleValid = validateMentorshipCycle(dto, context);
    final boolean revieweeValid = validateRevieweeId(dto, context);
    final boolean ratingValid = validateRating(dto, context);
    final boolean textValid = validateFeedbackText(dto, context);
    return cycleValid && revieweeValid && ratingValid && textValid;
  }

  private boolean validateFeedbackText(
      final FeedbackDto dto, final ConstraintValidatorContext context) {
    final String text = dto.getFeedbackText();
    if (text != null
        && !text.isBlank()
        && text.length() >= FeedbackDto.MIN_FEEDBACK_LENGTH) {
      final String stripped = text.strip();
      if (stripped.length() < FeedbackDto.MIN_FEEDBACK_LENGTH) {
        context
            .buildConstraintViolationWithTemplate(
                "Feedback description must be at least "
                    + FeedbackDto.MIN_FEEDBACK_LENGTH
                    + " characters")
            .addPropertyNode("feedbackText")
            .addConstraintViolation();
        return false;
      }
    }
    return true;
  }

  private boolean validateMentorshipCycle(
      final FeedbackDto dto, final ConstraintValidatorContext context) {
    // Validate mentorshipCycleId for MENTORSHIP_PROGRAM and MENTOR_REVIEW
    if ((dto.getFeedbackType() == FeedbackType.MENTORSHIP_PROGRAM
            || dto.getFeedbackType() == FeedbackType.MENTOR_REVIEW)
        && dto.getMentorshipCycleId() == null) {
      context
          .buildConstraintViolationWithTemplate(
              "mentorshipCycleId is required for " + dto.getFeedbackType() + " feedback")
          .addPropertyNode("mentorshipCycleId")
          .addConstraintViolation();
      return false;
    }
    return true;
  }

  private boolean validateRevieweeId(
      final FeedbackDto dto, final ConstraintValidatorContext context) {
    if (dto.getFeedbackType() != FeedbackType.MENTOR_REVIEW) {
      return true;
    }
    if (dto.getRevieweeId() == null) {
      context
          .buildConstraintViolationWithTemplate("revieweeId is required for MENTOR_REVIEW feedback")
          .addPropertyNode("revieweeId")
          .addConstraintViolation();
      return false;
    }
    if (dto.getReviewerId() != null && dto.getReviewerId().equals(dto.getRevieweeId())) {
      context
          .buildConstraintViolationWithTemplate(
              "reviewerId and revieweeId cannot be the same for MENTOR_REVIEW feedback")
          .addPropertyNode("revieweeId")
          .addConstraintViolation();
      return false;
    }
    return true;
  }

  private boolean validateRating(final FeedbackDto dto, final ConstraintValidatorContext context) {
    // Validate rating for MENTOR_REVIEW and MENTORSHIP_PROGRAM
    if ((dto.getFeedbackType() == FeedbackType.MENTOR_REVIEW
            || dto.getFeedbackType() == FeedbackType.MENTORSHIP_PROGRAM)
        && dto.getRating() == null) {
      context
          .buildConstraintViolationWithTemplate(
              "rating is required for " + dto.getFeedbackType() + " feedback")
          .addPropertyNode("rating")
          .addConstraintViolation();
      return false;
    }
    return true;
  }
}
