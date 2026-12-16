package com.wcc.platform.controller;

import static com.wcc.platform.domain.auth.Permission.MENTOR_APPROVE;

import com.wcc.platform.configuration.security.RequiresPermission;
import com.wcc.platform.configuration.security.RequiresRole;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.domain.platform.mentorship.MentorRejectionRequest;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.service.AuthService;
import com.wcc.platform.service.MentorshipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Rest controller for mentors page apis. */
@RestController
@RequestMapping("/api/platform/v1")
@SecurityRequirement(name = "apiKey")
@Tag(
    name = "Platform: Mentors",
    description = "APIs for mentor registration, approval, and management")
@AllArgsConstructor
@Validated
public class MentorController {

  private final MentorshipService mentorshipService;
  private final AuthService authService;
  private final Validator validator;

  /**
   * API to retrieve information about mentors.
   *
   * @return List of all mentors.
   */
  @GetMapping("/mentors")
  @Operation(
      summary = "API to retrieve a list of all mentors with access to restricted area",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @RequiresRole({RoleType.ADMIN, RoleType.LEADER, RoleType.MENTORSHIP_ADMIN})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<List<MentorDto>> getAllMentors() {
    final List<MentorDto> mentors = mentorshipService.getAllMentors();
    return ResponseEntity.ok(mentors);
  }

  /**
   * API to retrieve a mentor by ID. Accessible by ADMIN, LEADER, MENTORSHIP_ADMIN, or the mentor
   * themselves (ownership check on memberId).
   *
   * @param mentorId mentor's unique identifier
   * @return mentor data
   */
  @GetMapping("/mentors/{mentorId}")
  @Operation(
      summary = "API to retrieve a mentor by mentor id with access to restricted area",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<MentorDto> getMentorById(
      @Parameter(description = "Mentor ID") @PathVariable final Long mentorId) {
    authService.requireSelfOrRoles(
        mentorId, RoleType.ADMIN, RoleType.LEADER, RoleType.MENTORSHIP_ADMIN);
    final MentorDto mentor = mentorshipService.getMentorById(mentorId);
    return ResponseEntity.ok(mentor);
  }

  /**
   * API to create mentor. Profile status is set by the server to PENDING; any value in the request
   * is ignored.
   *
   * @param mentorDto mentor registration payload for request
   * @return Created mentor with status PENDING.
   */
  @PostMapping("/mentors")
  @Operation(summary = "API to submit mentor registration")
  @ResponseStatus(HttpStatus.CREATED)
  public ResponseEntity<MentorDto> createMentor(@Valid @RequestBody final MentorDto mentorDto) {
    validateAdHocAvailability(mentorDto);
    final var savedMentor = mentorshipService.create(mentorDto.toMentor());
    return new ResponseEntity<>(savedMentor.toDto(), HttpStatus.CREATED);
  }

  /**
   * API to update mentor information.
   *
   * @param mentorId mentor's unique identifier
   * @param mentorDto MentorDto with updated mentor's data
   * @return Updated mentor
   */
  @PutMapping("/mentors/{mentorId}")
  @Operation(
      summary = "API to update mentor data",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Mentor> updateMentor(
      @Valid @PathVariable final Long mentorId, @RequestBody final MentorDto mentorDto) {
    authService.requireSelfOrRoles(mentorId, RoleType.ADMIN, RoleType.MENTORSHIP_ADMIN);
    validateAdHocAvailability(mentorDto);
    return new ResponseEntity<>(mentorshipService.updateMentor(mentorId, mentorDto), HttpStatus.OK);
  }

  /**
   * API to accept mentor registration.
   *
   * @param mentorId mentor's unique identifier
   * @return updated mentor with active status.
   */
  @PatchMapping("/mentors/{mentorId}/accept")
  @RequiresPermission(MENTOR_APPROVE)
  @Operation(
      summary = "API to accept mentor registration",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Mentor> acceptMentor(@Valid @PathVariable final Long mentorId) {
    return new ResponseEntity<>(mentorshipService.activateMentor(mentorId), HttpStatus.OK);
  }

  /**
   * API to reject mentor registration.
   *
   * @param mentorId mentor's unique identifier
   * @return updated mentor with rejected status.
   */
  @PatchMapping("/mentors/{mentorId}/reject")
  @RequiresPermission(MENTOR_APPROVE)
  @Operation(
      summary = "API to reject mentor registration",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Mentor> rejectMentor(
      @PathVariable final Long mentorId,
      @Valid @RequestBody final MentorRejectionRequest rejectionRequest) {
    return new ResponseEntity<>(
        mentorshipService.rejectMentor(mentorId, rejectionRequest.reason()), HttpStatus.OK);
  }

  /**
   * API to ban a mentor.
   *
   * @param mentorId mentor's unique identifier
   * @return updated mentor with banned status.
   */
  @PatchMapping("/mentors/{mentorId}/ban")
  @RequiresPermission(MENTOR_APPROVE)
  @Operation(
      summary = "API to ban a mentor",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Mentor> banMentor(@Valid @PathVariable final Long mentorId) {
    return new ResponseEntity<>(mentorshipService.banMentor(mentorId), HttpStatus.OK);
  }

  /**
   * API to disable a mentor.
   *
   * @param mentorId mentor's unique identifier
   * @return updated mentor with disabled status.
   */
  @PatchMapping("/mentors/{mentorId}/disable")
  @RequiresPermission(MENTOR_APPROVE)
  @Operation(
      summary = "API to disable a mentor",
      security = {@SecurityRequirement(name = "bearerAuth")})
  @ResponseStatus(HttpStatus.OK)
  public ResponseEntity<Mentor> disableMentor(@Valid @PathVariable final Long mentorId) {
    return new ResponseEntity<>(mentorshipService.disableMentor(mentorId), HttpStatus.OK);
  }

  /**
   * Validates only the ad-hoc availability entries of a mentor update payload. The update body is
   * not validated as a whole, so partial updates without the other mentor fields keep working.
   *
   * @param mentorDto mentor payload received on update
   * @throws IllegalArgumentException when an ad-hoc entry breaks its constraints, listing each
   *     violation as {@code path: message}
   */
  private void validateAdHocAvailability(final MentorDto mentorDto) {
    if (mentorDto.getMenteeSection() == null) {
      return;
    }
    final String violations = mentorDto.getMenteeSection().adHocViolations(validator);
    if (!violations.isEmpty()) {
      throw new IllegalArgumentException(violations);
    }
  }
}
