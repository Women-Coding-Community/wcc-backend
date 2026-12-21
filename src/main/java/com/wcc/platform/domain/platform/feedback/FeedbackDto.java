package com.wcc.platform.domain.platform.feedback;

import com.wcc.platform.domain.platform.feedback.validation.ValidFeedback;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** DTO for feedback creation/update - uses IDs for member identification. */
@Getter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@ValidFeedback
public class FeedbackDto {
  public static final int MIN_FEEDBACK_LENGTH = 200;
  public static final int MAX_FEEDBACK_LENGTH = 5000;

  private Long id;
  @NotNull private Long reviewerId;
  private Long revieweeId;
  private Long mentorshipCycleId;
  @NotNull private FeedbackType feedbackType;

  @Min(1)
  @Max(5)
  private Integer rating;

  @NotBlank
  @Size(
      min = MIN_FEEDBACK_LENGTH,
      max = MAX_FEEDBACK_LENGTH,
      message = "Feedback description must be at least 200 characters (max 5000)")
  private String feedbackText;

  @Min(2000)
  @Max(2100)
  private Integer year;

  @NotNull private Boolean isAnonymous;

  /**
   * Convert to domain object.
   *
   * @return Feedback domain entity
   */
  public Feedback merge() {
    return Feedback.builder()
        .id(id)
        .reviewerId(reviewerId)
        .revieweeId(revieweeId)
        .mentorshipCycleId(mentorshipCycleId)
        .feedbackType(feedbackType)
        .rating(rating)
        .feedbackText(feedbackText != null ? feedbackText.strip() : null)
        .year(year)
        .isAnonymous(isAnonymous)
        .isApproved(false) // Default - requires admin approval
        .status(FeedbackStatus.PENDING)
        .build();
  }
}
