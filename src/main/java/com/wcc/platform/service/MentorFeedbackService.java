package com.wcc.platform.service;

import com.wcc.platform.domain.cms.pages.mentorship.FeedbackItem;
import com.wcc.platform.domain.cms.pages.mentorship.FeedbackSection;
import com.wcc.platform.domain.platform.feedback.Feedback;
import com.wcc.platform.domain.platform.feedback.FeedbackSearchCriteria;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.repository.FeedbackRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import java.time.OffsetDateTime;
import java.time.Year;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/** Loads approved mentor reviews and maps them into public mentor feedback sections. */
@Service
@RequiredArgsConstructor
public class MentorFeedbackService {

  private static final String SECTION_TITLE = "Reviews";
  private static final String ANONYMOUS_LABEL = "Anonymous";

  private static final FeedbackSearchCriteria APPROVED_REVIEWS =
      FeedbackSearchCriteria.builder()
          .feedbackType(FeedbackType.MENTOR_REVIEW)
          .status(FeedbackStatus.APPROVED)
          .isApproved(true)
          .build();

  private static final Comparator<Feedback> NEWEST_FIRST =
      Comparator.comparing(Feedback::getYear, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(Feedback::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(Feedback::getId, Comparator.nullsLast(Comparator.reverseOrder()));

  private final FeedbackRepository feedbackRepository;
  private final MentorshipCycleRepository cycleRepository;

  /**
   * Attaches approved mentor reviews to each mentor DTO in a single batch query.
   *
   * @param mentors list of mentor DTOs to enrich
   * @return enriched mentor DTO list
   */
  public List<MentorDto> enrichMentors(final List<MentorDto> mentors) {
    if (mentors == null || mentors.isEmpty()) {
      return mentors == null ? List.of() : mentors;
    }
    final Map<Long, FeedbackSection> feedbackByMentor = getApprovedFeedbackByMentor();
    if (feedbackByMentor.isEmpty()) {
      return mentors;
    }
    return mentors.stream().map(dto -> attachFeedback(dto, feedbackByMentor)).toList();
  }

  /**
   * Attaches approved mentor reviews to a single mentor DTO.
   *
   * @param mentor mentor DTO to enrich
   * @return enriched mentor DTO
   */
  public MentorDto enrichMentor(final MentorDto mentor) {
    if (mentor == null || mentor.getId() == null) {
      return mentor;
    }
    return getApprovedFeedbackForMentor(mentor.getId())
        .map(mentor::withFeedbackSection)
        .orElse(mentor);
  }

  /**
   * Returns approved mentor reviews grouped by mentor (reviewee) ID.
   *
   * @return map of mentor ID to {@link FeedbackSection}
   */
  public Map<Long, FeedbackSection> getApprovedFeedbackByMentor() {
    final List<Feedback> approvedReviews =
        filterPublicReviews(feedbackRepository.getAll(APPROVED_REVIEWS));
    if (approvedReviews.isEmpty()) {
      return Map.of();
    }

    final Map<Long, String> cycleTypes = loadCycleTypes();
    final Map<Long, List<Feedback>> grouped =
        approvedReviews.stream().collect(Collectors.groupingBy(Feedback::getRevieweeId));

    return grouped.entrySet().stream()
        .collect(
            Collectors.toMap(
                Map.Entry::getKey, entry -> toFeedbackSection(entry.getValue(), cycleTypes)));
  }

  /**
   * Returns approved mentor reviews for a single mentor.
   *
   * @param mentorId the mentor's member ID
   * @return optional {@link FeedbackSection}, empty when the mentor has no approved reviews
   */
  public Optional<FeedbackSection> getApprovedFeedbackForMentor(final Long mentorId) {
    if (mentorId == null) {
      return Optional.empty();
    }

    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder()
            .revieweeId(mentorId)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .status(FeedbackStatus.APPROVED)
            .isApproved(true)
            .build();
    final List<Feedback> approvedReviews = filterPublicReviews(feedbackRepository.getAll(criteria));
    if (approvedReviews.isEmpty()) {
      return Optional.empty();
    }

    return Optional.of(toFeedbackSection(approvedReviews, loadCycleTypes()));
  }

  private MentorDto attachFeedback(
      final MentorDto dto, final Map<Long, FeedbackSection> feedbackByMentor) {
    final Long mentorId = dto.getId();
    if (mentorId == null) {
      return dto;
    }
    return dto.withFeedbackSection(feedbackByMentor.get(mentorId));
  }

  private List<Feedback> filterPublicReviews(final List<Feedback> feedbacks) {
    if (feedbacks == null || feedbacks.isEmpty()) {
      return List.of();
    }
    return feedbacks.stream().filter(this::isPublicMentorReview).toList();
  }

  private boolean isPublicMentorReview(final Feedback feedback) {
    final boolean approved =
        feedback != null
            && (feedback.getStatus() == FeedbackStatus.APPROVED
                || (feedback.getStatus() == null && Boolean.TRUE.equals(feedback.getIsApproved())));
    return approved
        && feedback.getFeedbackType() == FeedbackType.MENTOR_REVIEW
        && feedback.getRevieweeId() != null
        && StringUtils.isNotBlank(feedback.getFeedbackText());
  }

  private Map<Long, String> loadCycleTypes() {
    final List<MentorshipCycleEntity> cycles = cycleRepository.getAll();
    if (cycles == null || cycles.isEmpty()) {
      return Map.of();
    }

    return cycles.stream()
        .filter(cycle -> cycle.getCycleId() != null && cycle.getMentorshipType() != null)
        .collect(
            Collectors.toMap(
                MentorshipCycleEntity::getCycleId,
                this::cycleTypeDescription,
                (first, second) -> first));
  }

  private String cycleTypeDescription(final MentorshipCycleEntity cycle) {
    final MentorshipType mentorshipType = cycle.getMentorshipType();
    return mentorshipType.getDescription();
  }

  private FeedbackSection toFeedbackSection(
      final List<Feedback> feedbacks, final Map<Long, String> cycleTypes) {
    final List<FeedbackItem> items =
        feedbacks.stream()
            .sorted(NEWEST_FIRST)
            .map(feedback -> toFeedbackItem(feedback, cycleTypes))
            .toList();
    return new FeedbackSection(SECTION_TITLE, items);
  }

  private FeedbackItem toFeedbackItem(
      final Feedback feedback, final Map<Long, String> cycleTypes) {
    final Integer ratingValue = feedback.getRating();
    return new FeedbackItem(
        resolveReviewerName(feedback),
        feedback.getFeedbackText(),
        MemberType.MENTEE,
        resolveYear(feedback),
        resolveDate(feedback),
        ratingValue != null ? String.valueOf(ratingValue) : null,
        resolveCycleType(feedback, cycleTypes));
  }

  private String resolveReviewerName(final Feedback feedback) {
    if (Boolean.TRUE.equals(feedback.getIsAnonymous())) {
      return ANONYMOUS_LABEL;
    }
    final String reviewerName = feedback.getReviewerName();
    return StringUtils.isNotBlank(reviewerName) ? reviewerName : ANONYMOUS_LABEL;
  }

  private Year resolveYear(final Feedback feedback) {
    final Integer reviewYear = feedback.getYear();
    if (reviewYear != null) {
      return Year.of(reviewYear);
    }
    final OffsetDateTime createdAt = feedback.getCreatedAt();
    return createdAt != null ? Year.of(createdAt.getYear()) : null;
  }

  private String resolveDate(final Feedback feedback) {
    final Integer reviewYear = feedback.getYear();
    final OffsetDateTime createdAt = feedback.getCreatedAt();
    if (reviewYear != null) {
      if (createdAt != null && createdAt.getYear() == reviewYear) {
        return createdAt.toLocalDate().toString();
      }
      return String.valueOf(reviewYear);
    }
    return createdAt != null ? createdAt.toLocalDate().toString() : null;
  }

  private String resolveCycleType(final Feedback feedback, final Map<Long, String> cycleTypes) {
    final Long cycleId = feedback.getMentorshipCycleId();
    return cycleId != null ? cycleTypes.get(cycleId) : null;
  }
}
