package com.wcc.platform.service;

import com.wcc.platform.domain.exceptions.FeedbackNotFoundException;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.platform.feedback.Feedback;
import com.wcc.platform.domain.platform.feedback.FeedbackDto;
import com.wcc.platform.domain.platform.feedback.FeedbackSearchCriteria;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import com.wcc.platform.repository.FeedbackRepository;
import com.wcc.platform.repository.MemberRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Feedback service. */
@Slf4j
@Service
public class FeedbackService {

  private static final String REVIEWER_ROLE = "Reviewer";
  private static final String REVIEWEE_ROLE = "Reviewee";

  private static final Comparator<Feedback> NEWEST_FIRST =
      Comparator.comparing(Feedback::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(Feedback::getId, Comparator.nullsLast(Comparator.reverseOrder()));

  private final FeedbackRepository feedbackRepository;
  private final MemberRepository memberRepository;

  public FeedbackService(
      final FeedbackRepository feedbackRepository, final MemberRepository memberRepository) {
    this.feedbackRepository = feedbackRepository;
    this.memberRepository = memberRepository;
  }

  /**
   * Create new feedback. Validates that reviewer/reviewee exists (if provided).
   *
   * @return created Feedback
   */
  public Feedback createFeedback(final FeedbackDto feedbackDto) {
    validateMemberExists(feedbackDto.getReviewerId(), REVIEWER_ROLE);
    final Feedback feedback = feedbackDto.merge();

    if (feedback.getRevieweeId() != null) {
      validateMemberExists(feedback.getRevieweeId(), REVIEWEE_ROLE);
    }

    log.info("Creating feedback of type {}", feedback.getFeedbackType());

    return feedbackRepository.create(feedback);
  }

  /**
   * Update feedback within the caller's moderation scope. Resets approval/status to PENDING for
   * re-review.
   *
   * @return updated Feedback
   */
  @Transactional
  public Feedback updateFeedback(
      final Long feedbackId,
      final FeedbackDto feedbackDto,
      final Set<FeedbackType> allowedTypes) {
    findAndValidateScope(feedbackId, allowedTypes);
    if (allowedTypes != null && !allowedTypes.contains(feedbackDto.getFeedbackType())) {
      throw new ForbiddenException(
          "Not authorized to moderate feedback of type " + feedbackDto.getFeedbackType());
    }

    validateMemberExists(feedbackDto.getReviewerId(), REVIEWER_ROLE);

    final Feedback updatedFeedback = feedbackDto.merge();

    updatedFeedback.setId(feedbackId);
    updatedFeedback.setIsApproved(false);
    updatedFeedback.setStatus(FeedbackStatus.PENDING);
    updatedFeedback.setIsAnonymous(feedbackDto.getIsAnonymous());

    if (updatedFeedback.getRevieweeId() != null) {
      validateMemberExists(updatedFeedback.getRevieweeId(), REVIEWEE_ROLE);
    }

    return feedbackRepository.update(feedbackId, updatedFeedback);
  }

  /**
   * Get approved feedback by ID.
   *
   * @return Feedback if found and approved
   */
  public Feedback getFeedbackById(final Long feedbackId) {
    final Feedback feedback =
        feedbackRepository
            .findById(feedbackId)
            .orElseThrow(() -> new FeedbackNotFoundException(feedbackId));
    if (resolveStatus(feedback) != FeedbackStatus.APPROVED) {
      throw new FeedbackNotFoundException(feedbackId);
    }
    return maskAnonymous(feedback);
  }

  /** Approve feedback for public display within the caller's moderation scope. */
  @Transactional
  public void approveFeedback(final Long feedbackId, final Set<FeedbackType> allowedTypes) {
    findAndValidateScope(feedbackId, allowedTypes);
    feedbackRepository.approveFeedback(feedbackId);
  }

  /**
   * Mark feedback as NOT_PUBLISHED (reviewed, excluded from public website, not deleted) within the
   * caller's moderation scope.
   */
  @Transactional
  public void unpublishFeedback(final Long feedbackId, final Set<FeedbackType> allowedTypes) {
    findAndValidateScope(feedbackId, allowedTypes);
    feedbackRepository.updateStatus(feedbackId, FeedbackStatus.NOT_PUBLISHED);
  }

  /** Update anonymous status of feedback (to hide/show reviewer name) within moderation scope. */
  @Transactional
  public void updateFeedbackAnonymousStatus(
      final Long feedbackId, final Boolean isAnonymous, final Set<FeedbackType> allowedTypes) {
    findAndValidateScope(feedbackId, allowedTypes);
    feedbackRepository.updateAnonymousStatus(feedbackId, isAnonymous);
  }

  /** Delete feedback by ID within the caller's moderation scope. */
  @Transactional
  public void deleteFeedback(final Long feedbackId, final Set<FeedbackType> allowedTypes) {
    findAndValidateScope(feedbackId, allowedTypes);
    feedbackRepository.deleteById(feedbackId);
  }

  private void findAndValidateScope(final Long feedbackId, final Set<FeedbackType> allowedTypes) {
    final Feedback feedback =
        feedbackRepository
            .findById(feedbackId)
            .orElseThrow(() -> new FeedbackNotFoundException(feedbackId));
    if (allowedTypes != null && !allowedTypes.contains(feedback.getFeedbackType())) {
      throw new ForbiddenException(
          "Not authorized to moderate feedback of type " + feedback.getFeedbackType());
    }
  }

  /**
   * Get all feedbacks matching the specified search criteria.
   *
   * @param criteria the search criteria to filter feedbacks
   * @return List of feedbacks
   */
  public List<Feedback> getAllFeedback(final FeedbackSearchCriteria criteria) {
    if (criteria != null && criteria.getReviewerId() != null) {
      validateMemberExists(criteria.getReviewerId(), REVIEWER_ROLE);
    }
    if (criteria != null && criteria.getRevieweeId() != null) {
      validateMemberExists(criteria.getRevieweeId(), REVIEWEE_ROLE);
    }

    return feedbackRepository.getAll(criteria).stream()
        .filter(feedback -> matchesCriteria(feedback, criteria))
        .map(this::maskAnonymous)
        .toList();
  }

  /**
   * Return all feedback submitted by the given member across every moderation status (read-only).
   *
   * @param reviewerId the authenticated member's ID
   * @return List of feedbacks submitted by the member, newest first
   */
  public List<Feedback> getSentFeedback(final Long reviewerId) {
    if (reviewerId == null) {
      return List.of();
    }
    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder().reviewerId(reviewerId).build();
    return feedbackRepository.getAll(criteria).stream().sorted(NEWEST_FIRST).toList();
  }

  /**
   * Return approved mentor reviews received by the given mentor, masking anonymous reviewers.
   *
   * @param mentorId the authenticated mentor's member ID
   * @return List of approved mentor reviews received by the mentor, newest first
   */
  public List<Feedback> getReceivedMentorFeedback(final Long mentorId) {
    if (mentorId == null) {
      return List.of();
    }
    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder()
            .revieweeId(mentorId)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .status(FeedbackStatus.APPROVED)
            .isApproved(true)
            .build();
    return feedbackRepository.getAll(criteria).stream()
        .filter(
            feedback ->
                feedback.getFeedbackType() == FeedbackType.MENTOR_REVIEW
                    && resolveStatus(feedback) == FeedbackStatus.APPROVED)
        .map(this::maskAnonymous)
        .sorted(NEWEST_FIRST)
        .toList();
  }

  private boolean matchesCriteria(
      final Feedback feedback, final FeedbackSearchCriteria criteria) {
    if (criteria != null
        && criteria.getReviewerId() != null
        && Boolean.TRUE.equals(feedback.getIsAnonymous())) {
      return false;
    }
    final FeedbackStatus actualStatus = resolveStatus(feedback);
    if (criteria != null && criteria.getStatus() != null) {
      return actualStatus == criteria.getStatus();
    }
    if (criteria != null && criteria.getIsApproved() != null) {
      final boolean approved = actualStatus == FeedbackStatus.APPROVED;
      return approved == criteria.getIsApproved();
    }
    return actualStatus == FeedbackStatus.APPROVED;
  }

  private FeedbackStatus resolveStatus(final Feedback feedback) {
    if (feedback.getStatus() != null) {
      return feedback.getStatus();
    }
    return Boolean.TRUE.equals(feedback.getIsApproved())
        ? FeedbackStatus.APPROVED
        : FeedbackStatus.PENDING;
  }

  /** Hides reviewer identity when feedback is marked anonymous. */
  private Feedback maskAnonymous(final Feedback feedback) {
    if (Boolean.TRUE.equals(feedback.getIsAnonymous())) {
      return feedback.toBuilder().reviewerId(null).reviewerName(null).build();
    }
    return feedback;
  }

  private void validateMemberExists(final Long memberId, final String roleLabel) {
    memberRepository
        .findById(memberId)
        .orElseThrow(
            () -> {
              log.warn("{} with ID {} not found", roleLabel, memberId);
              return new MemberNotFoundException(memberId);
            });
  }
}
