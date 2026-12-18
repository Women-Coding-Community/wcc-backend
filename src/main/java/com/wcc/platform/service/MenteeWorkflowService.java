package com.wcc.platform.service;

import com.wcc.platform.domain.exceptions.ApplicationMenteeWorkflowException;
import com.wcc.platform.domain.exceptions.ApplicationNotFoundException;
import com.wcc.platform.domain.exceptions.ApplicationWithdrawNotAllowedException;
import com.wcc.platform.domain.exceptions.ContentNotFoundException;
import com.wcc.platform.domain.exceptions.DuplicateApplicationException;
import com.wcc.platform.domain.exceptions.MentorCapacityExceededException;
import com.wcc.platform.domain.exceptions.MentorNotFoundException;
import com.wcc.platform.domain.platform.mentorship.ApplicationStatus;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.mentorship.MenteeApplication;
import com.wcc.platform.domain.platform.mentorship.MenteeApplicationAdminResponse;
import com.wcc.platform.domain.platform.mentorship.MenteeApplicationResponse;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.repository.MenteeApplicationRepository;
import com.wcc.platform.repository.MenteeRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import com.wcc.platform.repository.MentorshipMatchRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing mentee applications to mentors. Handles application submission, status
 * updates, and workflow transitions.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("PMD.ExcessiveImports")
public class MenteeWorkflowService {

  public static final String CYCLE_NOT_FOUND = "Cycle not found: ";
  private final MenteeApplicationRepository applicationRepository;
  private final MentorshipMatchRepository matchRepository;
  private final MentorshipCycleRepository cycleRepository;
  private final MenteeRepository menteeRepository;
  private final MentorshipService mentorshipService;
  private final MentorRepository mentorRepository;
  private final MentorshipMatchingService matchingService;

  /**
   * Find applications for admin view by cycle, statuses, and optionally mentor.
   *
   * @param cycleId the cycle ID
   * @param statuses the list of statuses
   * @param mentorId the optional mentor ID
   * @return list of applications with mentee profile
   */
  public List<MenteeApplicationAdminResponse> getApplicationsForAdmin(
      final Long cycleId, final List<ApplicationStatus> statuses, final Long mentorId) {

    final List<MenteeApplication> applications =
        mentorId != null
            ? applicationRepository.findByCycleAndStatusesAndMentor(cycleId, statuses, mentorId)
            : applicationRepository.findByCycleAndStatuses(cycleId, statuses);

    if (applications.isEmpty()) {
      return List.of();
    }

    final Set<Long> menteeIds =
        applications.stream().map(MenteeApplication::getMenteeId).collect(Collectors.toSet());

    final Map<Long, Mentee> menteeMap =
        menteeRepository.findAllById(List.copyOf(menteeIds)).stream()
            .collect(Collectors.toMap(Mentee::getId, Function.identity()));

    return applications.stream()
        .map(
            app ->
                new MenteeApplicationAdminResponse(
                    app.getApplicationId(),
                    app.getMenteeId(),
                    menteeMap.get(app.getMenteeId()),
                    app.getMentorId(),
                    app.getStatus(),
                    app.getMentorResponse(),
                    app.getAppliedAt()))
        .toList();
  }

  /**
   * Admin approves a mentee application.
   *
   * @param applicationId the application ID
   * @return updated application
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication approveApplication(final Long applicationId) {
    final MenteeApplication application = getApplicationOrThrow(applicationId);

    if (application.getStatus() != ApplicationStatus.PENDING) {
      throw new ContentNotFoundException("No pending application with id " + applicationId);
    }

    final Long mentorId = application.getMentorId();
    final Mentor mentor =
        mentorRepository
            .findById(mentorId)
            .orElseThrow(() -> new MentorNotFoundException("Mentor not found for id: " + mentorId));

    final MenteeApplication updated =
        applicationRepository.updateStatus(applicationId, ApplicationStatus.MENTOR_REVIEWING, null);

    log.info(
        "Application {} from mentee {} approved and to be reviewed by mentor {}",
        applicationId,
        application.getMenteeId(),
        mentorId);

    final Long cycleId = application.getCycleId();
    final MentorshipCycleEntity cycle =
        cycleRepository
            .findById(cycleId)
            .orElseThrow(() -> new IllegalArgumentException(CYCLE_NOT_FOUND + cycleId));

    mentorshipService
        .getNotificationService()
        .sendApplicationUpdate(Optional.of(application), updated);

    mentorshipService.getNotificationService().sendNewMenteesNotification(mentor, cycle);

    return updated;
  }

  /**
   * Admin rejects a mentee application. Automatically forwards to next priority mentor if
   * available. If no next mentor is available, triggers manual match.
   *
   * @param applicationId the application ID
   * @param reason reason for rejection
   * @return updated application
   * @throws ApplicationNotFoundException if application not found
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication rejectApplication(final Long applicationId, final String reason) {
    final MenteeApplication application = getApplicationOrThrow(applicationId);

    if (application.getStatus() != ApplicationStatus.PENDING) {
      throw new ContentNotFoundException("No pending application with id " + applicationId);
    }

    final MenteeApplication updated =
        applicationRepository.updateStatus(applicationId, ApplicationStatus.REJECTED, reason);

    log.info(
        "Application {} from mentee {} rejected by the Mentorship Team",
        applicationId,
        application.getMenteeId());

    mentorshipService
        .getNotificationService()
        .sendApplicationUpdate(Optional.of(application), updated);

    final boolean forwarded = forwardToNextPriorityMentor(application);
    if (!forwarded) {
      checkAndTriggerManualMatch(application.getMenteeId(), application.getCycleId());
    }

    return updated;
  }

  /**
   * Mentor accepts an application.
   *
   * @param applicationId the application ID
   * @param mentorResponse optional response message from mentor
   * @return updated application
   * @throws ApplicationNotFoundException if application not found
   * @throws MentorCapacityExceededException if mentor at capacity
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication acceptApplication(
      final Long applicationId, final String mentorResponse) {

    final MenteeApplication application = getApplicationOrThrow(applicationId);

    validateApplicationCanBeAccepted(application);
    final MentorshipCycleEntity cycle =
        checkMentorCapacity(application.getMentorId(), application.getCycleId());

    if (cycle.getMentorshipType() == MentorshipType.AD_HOC) {
      matchingService.confirmMatch(applicationId);
      return getApplicationOrThrow(applicationId);
    }

    final MenteeApplication updated =
        applicationRepository.updateStatus(
            applicationId, ApplicationStatus.MENTOR_ACCEPTED, mentorResponse);

    log.info(
        "Mentor {} accepted application {} from mentee {}",
        application.getMentorId(),
        applicationId,
        application.getMenteeId());

    mentorshipService
        .getNotificationService()
        .sendApplicationUpdate(Optional.of(application), updated);

    return updated;
  }

  /**
   * Mentor declines an application. Automatically forwards to next priority mentor if available. If
   * no next mentor is available, triggers manual match.
   *
   * @param applicationId the application ID
   * @param reason reason for declining
   * @return updated application
   * @throws ApplicationNotFoundException if application not found
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication declineApplication(final Long applicationId, final String reason) {

    final MenteeApplication application = getApplicationOrThrow(applicationId);

    final MenteeApplication updated =
        applicationRepository.updateStatus(
            applicationId, ApplicationStatus.MENTOR_DECLINED, reason);

    log.info(
        "Mentor {} declined application {} from mentee {}",
        application.getMentorId(),
        applicationId,
        application.getMenteeId());

    mentorshipService
        .getNotificationService()
        .sendApplicationUpdate(Optional.of(application), updated);

    final boolean forwarded = forwardToNextPriorityMentor(application);
    if (!forwarded) {
      checkAndTriggerManualMatch(application.getMenteeId(), application.getCycleId());
    }

    return updated;
  }

  /**
   * Mentee withdraws (drops) an application. Applications awaiting mentor action or team
   * confirmation after mentor acceptance can be withdrawn; matched or otherwise terminal
   * applications are left untouched.
   *
   * @param applicationId the application ID
   * @param reason reason for withdrawing
   * @return updated application
   * @throws ApplicationNotFoundException if application not found
   * @throws ApplicationWithdrawNotAllowedException if the application is not awaiting mentor action
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication withdrawApplication(final Long applicationId, final String reason) {

    final MenteeApplication application = getApplicationOrThrow(applicationId);

    final ApplicationStatus status = application.getStatus();
    if (!status.isPendingMentorAction() && status != ApplicationStatus.MENTOR_ACCEPTED) {
      throw new ApplicationWithdrawNotAllowedException(
          "Application cannot be withdrawn in status: " + status);
    }

    final MenteeApplication updated =
        applicationRepository.updateStatus(applicationId, ApplicationStatus.DROPPED, reason);

    log.info("Mentee {} withdrew application {}", application.getMenteeId(), applicationId);

    return updated;
  }

  /**
   * Get all applications for a mentee in a specific cycle, ordered by priority.
   *
   * @param menteeId the mentee ID
   * @param cycleId the cycle ID
   * @return list of applications ordered by priority
   */
  public List<MenteeApplication> getMenteeApplications(final Long menteeId, final Long cycleId) {
    if (menteeId == null) {
      return List.of();
    }

    return applicationRepository.findByMenteeAndCycleOrderByPriority(menteeId, cycleId);
  }

  /**
   * Get all applications to a specific mentor with enriched mentee information.
   *
   * @param mentorId the mentor ID
   * @return list of enriched application responses
   */
  public List<MenteeApplicationResponse> getMentorApplications(final Long mentorId) {
    final List<MenteeApplication> applications = applicationRepository.findByMentor(mentorId);
    return enrichApplications(applications);
  }

  private List<MenteeApplicationResponse> enrichApplications(
      final List<MenteeApplication> applications) {
    if (applications.isEmpty()) {
      return List.of();
    }

    final List<Long> menteeIds =
        applications.stream().map(MenteeApplication::getMenteeId).distinct().toList();

    final Map<Long, Mentee> menteeMap =
        menteeRepository.findAllById(menteeIds).stream()
            .collect(Collectors.toMap(Mentee::getId, Function.identity()));

    return applications.stream()
        .map(
            app -> {
              final Mentee mentee = menteeMap.get(app.getMenteeId());
              if (mentee != null) {
                return MenteeApplicationResponse.from(app, mentee);
              }
              return MenteeApplicationResponse.from(app);
            })
        .toList();
  }

  /**
   * Get applications by status.
   *
   * @param status the application status
   * @return list of applications with that status
   */
  public List<MenteeApplication> getApplicationsByStatus(final ApplicationStatus status) {
    return applicationRepository.findByStatus(status);
  }

  /**
   * Manually assigns a mentor to a mentee from the manual match queue. Validates mentor exists and
   * has capacity, checks for existing applications, closes the PENDING_MANUAL_MATCH placeholder,
   * and creates a new application.
   *
   * @param menteeId the mentee ID
   * @param cycleId the cycle ID
   * @param mentorId the mentor ID to assign
   * @param notes optional notes for the assignment
   * @return the newly created application
   */
  @Transactional
  @CacheEvict(
      value = {"mentorsAvailable", "unmatchedMentees", "menteeApplications"},
      allEntries = true)
  public MenteeApplication assignMentor(
      final Long menteeId, final Long cycleId, final Long mentorId, final String notes) {
    final Mentor mentor =
        mentorshipService
            .getMentorRepository()
            .findById(mentorId)
            .orElseThrow(() -> new MentorNotFoundException(mentorId));

    final var existingApp =
        applicationRepository.findByMenteeMentorCycle(menteeId, mentorId, cycleId);
    if (existingApp.isPresent()) {
      throw new DuplicateApplicationException(
          String.format(
              "Cannot assign mentor %d to mentee %d: application already exists with status %s",
              mentorId, menteeId, existingApp.get().getStatus()));
    }

    checkMentorCapacity(mentorId, cycleId);

    final var reason = "Manual assignment by admin [" + notes + "]";

    final MenteeApplication newApplication =
        MenteeApplication.builder()
            .menteeId(menteeId)
            .mentorId(mentorId)
            .cycleId(cycleId)
            .priorityOrder(null)
            .status(ApplicationStatus.MENTOR_REVIEWING)
            .applicationMessage(reason)
            .whyMentor(reason)
            .build();

    try {
      final MenteeApplication created = applicationRepository.create(newApplication);
      log.info("Manually assigned mentor {} to mentee {} in cycle {}", mentorId, menteeId, cycleId);

      final MentorshipCycleEntity cycle =
          cycleRepository
              .findById(cycleId)
              .orElseThrow(() -> new IllegalArgumentException(CYCLE_NOT_FOUND + cycleId));

      mentorshipService.getNotificationService().sendNewMenteesNotification(mentor, cycle);

      mentorshipService.getNotificationService().sendApplicationUpdate(Optional.empty(), created);

      return created;
    } catch (DuplicateApplicationException ex) {
      throw new ApplicationMenteeWorkflowException(ex.getMessage(), ex);
    }
  }

  /**
   * Confirms that no match was found for a mentee in the manual match queue. Sets the
   * PENDING_MANUAL_MATCH application to NO_MATCH_FOUND status. This is a terminal state - no
   * further actions are possible for this mentee in this cycle.
   *
   * @param menteeId the mentee ID
   * @param cycleId the cycle ID
   * @param reason the reason no match was found
   * @return the updated application
   * @throws ContentNotFoundException if no pending manual match exists
   */
  @Transactional
  public MenteeApplication confirmNoMatch(
      final Long menteeId, final Long cycleId, final String reason) {

    final var manualMatchApps =
        applicationRepository.findByMenteeCycleAndStatusOrderByPriority(
            menteeId, cycleId, ApplicationStatus.PENDING_MANUAL_MATCH);

    final MenteeApplication manualMatchApp =
        manualMatchApps.stream()
            .findFirst()
            .orElseThrow(
                () ->
                    new ContentNotFoundException(
                        String.format(
                            "No PENDING_MANUAL_MATCH application found for mentee %d in cycle %d",
                            menteeId, cycleId)));

    final MenteeApplication updated =
        applicationRepository.updateStatus(
            manualMatchApp.getApplicationId(), ApplicationStatus.NO_MATCH_FOUND, reason);

    log.info(
        "Confirmed no match found for mentee {} in cycle {}. Reason: {}",
        menteeId,
        cycleId,
        reason);

    mentorshipService
        .getNotificationService()
        .sendApplicationUpdate(Optional.of(manualMatchApp), updated);

    return updated;
  }

  private MenteeApplication getApplicationOrThrow(final Long applicationId) {
    return applicationRepository
        .findById(applicationId)
        .orElseThrow(() -> new ApplicationNotFoundException(applicationId));
  }

  private void validateApplicationCanBeAccepted(final MenteeApplication application) {
    if (!application.canBeModified()) {
      throw new ApplicationMenteeWorkflowException(
          "Application is in terminal state: " + application.getStatus());
    }
  }

  private MentorshipCycleEntity checkMentorCapacity(final Long mentorId, final Long cycleId) {
    final MentorshipCycleEntity cycle =
        cycleRepository
            .findById(cycleId)
            .orElseThrow(() -> new IllegalArgumentException(CYCLE_NOT_FOUND + cycleId));

    final int currentMentees =
        matchRepository.countActiveMenteesByMentorAndCycle(mentorId, cycleId);

    if (currentMentees >= cycle.getMaxMenteesPerMentor()) {
      throw new MentorCapacityExceededException(
          String.format(
              "Mentor %d has reached maximum capacity (%d) for cycle %d",
              mentorId, cycle.getMaxMenteesPerMentor(), cycleId));
    }

    return cycle;
  }

  /**
   * Forwards to the next priority mentor by finding the next pending application with a higher
   * priority order and moves it to MENTOR_REVIEWING status. Applications without a priority order
   * (manually assigned by an admin) are not part of the priority chain, so they neither forward nor
   * receive forwarding.
   *
   * @param currentApplication the application that was just rejected/declined
   * @return true if forwarding succeeded, false if no next mentor available
   */
  private boolean forwardToNextPriorityMentor(final MenteeApplication currentApplication) {
    final Integer currentPriority = currentApplication.getPriorityOrder();
    if (currentPriority == null) {
      return false;
    }

    final List<MenteeApplication> allApplications =
        applicationRepository.findByMenteeAndCycleOrderByPriority(
            currentApplication.getMenteeId(), currentApplication.getCycleId());

    final var nextApplication =
        allApplications.stream()
            .filter(app -> app.getStatus() == ApplicationStatus.PENDING)
            .filter(app -> app.getPriorityOrder() != null)
            .filter(app -> app.getPriorityOrder() > currentPriority)
            .findFirst();

    if (nextApplication.isPresent()) {
      final MenteeApplication nextApp = nextApplication.get();
      final var nextAppUpdated =
          applicationRepository.updateStatus(
              nextApp.getApplicationId(), ApplicationStatus.MENTOR_REVIEWING, "[Next Priority]");

      log.info(
          "Forwarded application to next priority mentor {} for mentee {}",
          nextApp.getMentorId(),
          nextApp.getMenteeId());

      mentorshipService
          .getNotificationService()
          .sendApplicationUpdate(Optional.of(nextApp), nextAppUpdated);

      return true;
    }

    return false;
  }

  /**
   * Checks if all applications for a mentee in a cycle are in non-forwardable states (cannot lead
   * to a match). If so, creates a PENDING_MANUAL_MATCH application to indicate the mentee needs
   * manual matching by the mentorship team.
   *
   * @param menteeId the mentee ID
   * @param cycleId the cycle ID
   */
  private void checkAndTriggerManualMatch(final Long menteeId, final Long cycleId) {
    final List<MenteeApplication> allApplications =
        applicationRepository.findByMenteeAndCycleOrderByPriority(menteeId, cycleId);

    final boolean allNonForwardable =
        !allApplications.isEmpty()
            && allApplications.stream()
                .filter(app -> app.getMentorId() != null)
                .allMatch(app -> app.getStatus().isNonForwardable());

    if (allNonForwardable) {
      final var existingManualMatch =
          applicationRepository.findByMenteeCycleAndStatusOrderByPriority(
              menteeId, cycleId, ApplicationStatus.PENDING_MANUAL_MATCH);

      if (existingManualMatch.isEmpty()) {
        final MenteeApplication manualMatchApp =
            MenteeApplication.builder()
                .menteeId(menteeId)
                .mentorId(null)
                .cycleId(cycleId)
                .priorityOrder(null)
                .status(ApplicationStatus.PENDING_MANUAL_MATCH)
                .applicationMessage("All mentor applications exhausted - requires manual matching")
                .build();

        final MenteeApplication created = applicationRepository.create(manualMatchApp);

        log.info(
            "Created PENDING_MANUAL_MATCH application for mentee {} in cycle {} "
                + "as all applications are non-forwardable",
            menteeId,
            cycleId);

        mentorshipService.getNotificationService().sendApplicationUpdate(Optional.empty(), created);
      }
    }
  }
}
