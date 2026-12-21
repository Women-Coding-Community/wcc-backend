package com.wcc.platform.controller;

import com.wcc.platform.configuration.security.RequiresRole;
import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.platform.feedback.Feedback;
import com.wcc.platform.domain.platform.feedback.FeedbackDto;
import com.wcc.platform.domain.platform.feedback.FeedbackSearchCriteria;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.FeedbackService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Rest controller for feedback APIs. */
@RestController
@RequestMapping("/api/platform/v1/feedback")
@SecurityRequirement(name = "apiKey")
@Tag(name = "Feedback", description = "Feedback management APIs")
@AllArgsConstructor
@Validated
@SuppressWarnings("PMD.ExcessiveImports")
public class FeedbackController {

  private final FeedbackService feedbackService;
  private final AuthService authService;

  /**
   * API to retrieve all feedback with optional filters, scoped to the caller's moderation domain
   * (mentorship feedback for MENTORSHIP_ADMIN, community feedback for LEADER, all for ADMIN).
   *
   * @return List of feedback matching the criteria
   */
  @GetMapping
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Get all feedback with optional filters",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<Feedback>> getAllFeedback(
      @Parameter(description = "Reviewer ID") @RequestParam(required = false) final Long reviewerId,
      @Parameter(description = "Reviewee ID") @RequestParam(required = false) final Long revieweeId,
      @Parameter(description = "Mentorship Cycle ID") @RequestParam(required = false)
          final Long mentorshipCycleId,
      @Parameter(description = "Feedback Type") @RequestParam(required = false)
          final FeedbackType feedbackType,
      @Parameter(description = "Year") @RequestParam(required = false) @Min(2000) @Max(2100)
          final Integer year,
      @Parameter(description = "Anonymous status") @RequestParam(required = false)
          final Boolean isAnonymous,
      @Parameter(description = "Approved status") @RequestParam(required = false)
          final Boolean isApproved,
      @Parameter(description = "Moderation status") @RequestParam(required = false)
          final FeedbackStatus status) {
    final Set<FeedbackType> allowedTypes = resolveModerationTypes();
    if (feedbackType != null && !allowedTypes.contains(feedbackType)) {
      throw new ForbiddenException(
          "Not authorized to view feedback of type " + feedbackType);
    }

    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder()
            .reviewerId(reviewerId)
            .revieweeId(revieweeId)
            .mentorshipCycleId(mentorshipCycleId)
            .feedbackType(feedbackType)
            .year(year)
            .isAnonymous(isAnonymous)
            .isApproved(isApproved)
            .status(status)
            .build();

    final List<Feedback> feedback =
        feedbackService.getAllFeedback(criteria).stream()
            .filter(item -> allowedTypes.contains(item.getFeedbackType()))
            .toList();
    return ResponseEntity.ok(feedback);
  }

  /**
   * API for the signed-in member to view all feedback they have submitted (read-only) with status.
   *
   * @return List of feedback sent by the current member
   */
  @GetMapping("/sent")
  @Operation(
      summary = "Get feedback sent by the currently authenticated member",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<Feedback>> getSentFeedback() {
    return ResponseEntity.ok(feedbackService.getSentFeedback(currentMemberId()));
  }

  /**
   * API for the signed-in mentor to view approved mentor reviews received about them.
   *
   * @return List of approved mentor reviews received by the current mentor
   */
  @GetMapping("/received")
  @RequiresRole({RoleType.MENTOR, RoleType.ADMIN})
  @Operation(
      summary = "Get approved mentor feedback received by the currently authenticated mentor",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<Feedback>> getReceivedFeedback() {
    return ResponseEntity.ok(feedbackService.getReceivedMentorFeedback(currentMemberId()));
  }

  /**
   * API to retrieve feedback by ID.
   *
   * @param feedbackId ID of the feedback
   * @return Feedback details
   */
  @GetMapping("/{feedbackId}")
  @Operation(summary = "Get feedback by ID")
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Feedback> getFeedbackById(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId) {
    final Feedback feedback = feedbackService.getFeedbackById(feedbackId);
    return ResponseEntity.ok(feedback);
  }

  /**
   * API to create feedback.
   *
   * @param feedbackDto DTO containing feedback data
   * @return Created feedback
   */
  @PostMapping
  @Operation(
      summary = "Create feedback",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.CREATED)
  public ResponseEntity<Feedback> createFeedback(
      @Valid @RequestBody final FeedbackDto feedbackDto) {
    authService.requireSelfOrRoles(feedbackDto.getReviewerId(), RoleType.ADMIN);
    final Feedback feedback = feedbackService.createFeedback(feedbackDto);
    return new ResponseEntity<>(feedback, HttpStatus.CREATED);
  }

  /**
   * API to update feedback.
   *
   * @param feedbackId ID of the feedback to update
   * @param feedbackDto DTO with updated feedback data
   * @return Updated feedback
   */
  @PutMapping("/{feedbackId}")
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Update feedback",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Feedback> updateFeedback(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId,
      @Valid @RequestBody final FeedbackDto feedbackDto) {
    final Set<FeedbackType> allowedTypes = resolveModerationTypes();
    feedbackService.validateModerationScope(feedbackId, allowedTypes);
    if (!allowedTypes.contains(feedbackDto.getFeedbackType())) {
      throw new ForbiddenException(
          "Not authorized to moderate feedback of type " + feedbackDto.getFeedbackType());
    }
    final Feedback feedback = feedbackService.updateFeedback(feedbackId, feedbackDto);
    return ResponseEntity.ok(feedback);
  }

  /**
   * API to approve feedback for publication on the website.
   *
   * @param feedbackId ID of the feedback to approve
   * @return OK
   */
  @PatchMapping("/{feedbackId}/approve")
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Approve feedback for publication",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Void> approveFeedback(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId) {
    feedbackService.validateModerationScope(feedbackId, resolveModerationTypes());
    feedbackService.approveFeedback(feedbackId);
    return ResponseEntity.ok().build();
  }

  /**
   * API to mark feedback as NOT_PUBLISHED (reviewed, excluded from public website, kept in DB).
   *
   * @param feedbackId ID of the feedback to mark as not published
   * @return OK
   */
  @PatchMapping("/{feedbackId}/unpublish")
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Mark feedback as Not Published (not pending and not shown on the website)",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Void> unpublishFeedback(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId) {
    feedbackService.validateModerationScope(feedbackId, resolveModerationTypes());
    feedbackService.unpublishFeedback(feedbackId);
    return ResponseEntity.ok().build();
  }

  /**
   * API to set feedback anonymous status (to hide/show reviewer name).
   *
   * @param feedbackId ID of the feedback
   * @param isAnonymous true to hide reviewer name, false to show reviewer name
   * @return OK
   */
  @PatchMapping("/{feedbackId}/anonymous-status")
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Update feedback anonymous status (to hide/show reviewer name)",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Void> updateFeedbackAnonymousStatus(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId,
      @Parameter(description = "Is anonymous") @RequestParam final Boolean isAnonymous) {
    feedbackService.validateModerationScope(feedbackId, resolveModerationTypes());
    feedbackService.updateFeedbackAnonymousStatus(feedbackId, isAnonymous);
    return ResponseEntity.ok().build();
  }

  /**
   * API to delete feedback.
   *
   * @param feedbackId ID of the feedback to delete
   * @return No content
   */
  @DeleteMapping("/{feedbackId}")
  @RequiresRole({RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN, RoleType.LEADER})
  @Operation(
      summary = "Delete feedback",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public ResponseEntity<Void> deleteFeedback(
      @Parameter(description = "ID of the feedback") @PathVariable final Long feedbackId) {
    feedbackService.validateModerationScope(feedbackId, resolveModerationTypes());
    feedbackService.deleteFeedback(feedbackId);
    return ResponseEntity.noContent().build();
  }

  private Set<FeedbackType> resolveModerationTypes() {
    final UserAccount.User currentUser = authService.getCurrentUser();
    final Set<FeedbackType> allowedTypes = EnumSet.noneOf(FeedbackType.class);
    if (currentUser.hasAnyRole(RoleType.ADMIN)) {
      allowedTypes.addAll(EnumSet.allOf(FeedbackType.class));
    }
    if (currentUser.hasAnyRole(RoleType.MENTORSHIP_ADMIN)) {
      allowedTypes.add(FeedbackType.MENTOR_REVIEW);
      allowedTypes.add(FeedbackType.MENTORSHIP_PROGRAM);
    }
    if (currentUser.hasAnyRole(RoleType.LEADER)) {
      allowedTypes.add(FeedbackType.COMMUNITY_GENERAL);
    }
    if (allowedTypes.isEmpty()) {
      throw new ForbiddenException("Insufficient permissions to manage feedback");
    }
    return allowedTypes;
  }

  private Long currentMemberId() {
    final UserAccount.User currentUser = authService.getCurrentUser();
    final UserAccount account = currentUser.userAccount();
    return account != null ? account.getMemberId() : null;
  }
}
