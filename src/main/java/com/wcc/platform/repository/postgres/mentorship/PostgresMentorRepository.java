package com.wcc.platform.repository.postgres.mentorship;

import static com.wcc.platform.repository.postgres.constants.MentorConstants.COLUMN_MENTOR_ID;

import com.wcc.platform.configuration.CacheConfig;
import com.wcc.platform.configuration.EvictMentorshipCaches;
import com.wcc.platform.domain.exceptions.MentorNotFoundException;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.MatchStatus;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.postgres.component.MemberMapper;
import com.wcc.platform.repository.postgres.component.MentorMapper;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * A repository implementation for managing Mentor entities in a PostgreSQL database. Provides data
 * access methods for Mentor objects, leveraging JdbcTemplate for interaction with the database.
 *
 * <p>This class relies on SQL queries and mappers to interact with the database, ensuring effective
 * and type-safe ORM-like behavior for Mentor-specific data operations.
 *
 * <p>The repository is marked as a Spring `@Repository` to enable automatic exception translation
 * and dependency injection. It uses `@RequiredArgsConstructor` to generate constructors for
 * required dependencies.
 */
@Repository
@RequiredArgsConstructor
@SuppressWarnings("PMD.TooManyMethods")
public class PostgresMentorRepository implements MentorRepository {

  /* default */ static final String UPDATE_MENTOR_SQL =
      "UPDATE mentors SET "
          + "profile_status = ?, "
          + "bio = ?, "
          + "years_experience = ?, "
          + "spoken_languages = ?, "
          + "is_available = ?, "
          + "calendly_link = ?, "
          + "accept_male_mentee = ?, "
          + "accept_promote_social_media = ?, "
          + "meeting_link = ? "
          + "WHERE mentor_id = ?";
  private static final String SQL_SET_MENTOR_STATUS =
      "UPDATE mentors SET profile_status = ? WHERE mentor_id = ?";
  private static final String SQL_REJECT_MENTOR =
      "UPDATE mentors SET profile_status = ?, rejection_reason = ? WHERE mentor_id = ?";
  private static final String SQL_INSERT_MENTOR =
      "INSERT INTO mentors (mentor_id, profile_status, bio, years_experience, "
          + " spoken_languages, is_available, calendly_link, "
          + " accept_male_mentee, accept_promote_social_media, meeting_link) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
  private static final String SQL_GET_BY_ID = "SELECT * FROM mentors WHERE mentor_id = ?";
  private static final String SQL_DELETE_BY_ID = "DELETE FROM mentors WHERE mentor_id = ?";
  private static final String SQL_GET_BY_EMAIL =
      "SELECT mentors.* FROM mentors LEFT JOIN members ON mentors.mentor_id = members.id "
          + "WHERE members.email = ?";
  private static final String SQL_GET_ALL = "SELECT * FROM mentors ORDER BY mentor_id";
  private static final String SQL_GET_BY_STATUS =
      "SELECT * FROM mentors WHERE profile_status = ? ORDER BY mentor_id";
  private static final String SQL_FIND_ID_BY_EMAIL =
      "SELECT mentors.mentor_id FROM mentors LEFT JOIN members ON mentors.mentor_id = members.id"
          + " WHERE members.email = ?";
  private static final String SQL_MENTOR_CAPACITY =
      "SELECT m.* FROM mentors m "
          + "JOIN mentor_mentee_section mms ON m.mentor_id = mms.mentor_id "
          + "LEFT JOIN mentorship_matches mm ON m.mentor_id = mm.mentor_id "
          + "AND mm.cycle_id = ? AND mm.match_status = '"
          + MatchStatus.ACTIVE.getValue()
          + "' WHERE m.profile_status = "
          + ProfileStatus.ACTIVE.getStatusId()
          + " AND mms.long_term_num_mentee IS NOT NULL "
          + "GROUP BY m.mentor_id, mms.long_term_num_mentee "
          + "HAVING COUNT(mm.match_id) < mms.long_term_num_mentee";

  private final JdbcTemplate jdbc;
  private final MentorMapper mentorMapper;
  private final MemberMapper memberMapper;
  private final MemberRepository memberRepository;
  private final Validator validator;

  @Override
  public Optional<Mentor> findByEmail(final String email) {
    return jdbc.query(
        SQL_GET_BY_EMAIL,
        rs -> {
          if (rs.next()) {
            return Optional.of(mentorMapper.mapRowToMentor(rs));
          }
          return Optional.empty();
        },
        email.toLowerCase(Locale.ENGLISH));
  }

  @Override
  public List<Mentor> getAll() {
    return jdbc.query(SQL_GET_ALL, (rs, rowNum) -> mentorMapper.mapRowToMentor(rs));
  }

  @Override
  public Long findIdByEmail(final String email) {
    return jdbc.query(
        SQL_FIND_ID_BY_EMAIL,
        rs -> {
          if (rs.next()) {
            return rs.getLong(COLUMN_MENTOR_ID);
          }
          return null;
        },
        email.toLowerCase(Locale.ENGLISH));
  }

  @Override
  @Cacheable(value = CacheConfig.MENTORS_STATUS, key = "#status.getStatusId()")
  public List<Mentor> findAvailableMentors(final ProfileStatus status) {
    return jdbc.query(
        SQL_GET_BY_STATUS, (rs, rowNum) -> mentorMapper.mapRowToMentor(rs), status.getStatusId());
  }

  @Override
  @Cacheable(value = CacheConfig.MENTORS_AVAILABLE, key = "#cycleId")
  public List<Mentor> findMentorsWithAvailabilityForCycle(final Long cycleId) {
    return jdbc.query(
        SQL_MENTOR_CAPACITY, (rs, rowNum) -> mentorMapper.mapRowToMentor(rs), cycleId);
  }

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentor create(final Mentor mentor) {
    validate(mentor);

    final Long memberId;
    if (mentor.getId() != null && memberRepository.findById(mentor.getId()).isPresent()) {
      memberId = mentor.getId();
      memberMapper.updateMember(mentor, memberId);
    } else {
      memberId = memberMapper.addMember(mentor);
    }

    if (findById(memberId).isEmpty()) {
      addMentor(mentor, memberId);
    } else {
      updateMentor(mentor, memberId);
    }
    final var mentorAdded = findById(memberId);
    return mentorAdded.orElseThrow(
        () -> new MentorNotFoundException("Mentor not found after save for id: " + memberId));
  }

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentor update(final Long mentorId, final Mentor mentor) {
    validate(mentor);
    memberMapper.updateMember(mentor, mentorId);
    updateMentor(mentor, mentorId);
    return findById(mentorId)
        .orElseThrow(() -> new MentorNotFoundException("Mentor not found: " + mentorId));
  }

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentor updateProfileStatus(final Long mentorId, final ProfileStatus profileStatus) {
    jdbc.update(SQL_SET_MENTOR_STATUS, profileStatus.getStatusId(), mentorId);
    return findById(mentorId)
        .orElseThrow(() -> new MentorNotFoundException("Mentor not found: " + mentorId));
  }

  @Transactional
  @Override
  @EvictMentorshipCaches
  public Mentor updateToRejected(
      final Long mentorId, final ProfileStatus profileStatus, final String rejectionReason) {
    jdbc.update(SQL_REJECT_MENTOR, profileStatus.getStatusId(), rejectionReason, mentorId);
    return findById(mentorId)
        .orElseThrow(() -> new MentorNotFoundException("Mentor not found: " + mentorId));
  }

  private void validate(final Mentor mentor) {
    final var violations = validator.validate(mentor);
    if (!violations.isEmpty()) {
      throw new ConstraintViolationException(violations);
    }
  }

  @Override
  public Optional<Mentor> findById(final Long mentorId) {
    return jdbc.query(
        SQL_GET_BY_ID,
        rs -> {
          if (rs.next()) {
            return Optional.of(mentorMapper.mapRowToMentor(rs));
          }
          return Optional.empty();
        },
        mentorId);
  }

  @Override
  @EvictMentorshipCaches
  public void deleteById(final Long mentorId) {
    jdbc.update(SQL_DELETE_BY_ID, mentorId);
  }

  /** Inserts a new Mentor into the database, including related skills and mentee section. */
  private void addMentor(final Mentor mentor, final Long memberId) {
    insertMentor(mentor, memberId);
    mentorMapper.addMentor(mentor, memberId);
  }

  /** Inserts mentor-specific details into the mentor. */
  private void insertMentor(final Mentor mentor, final Long memberId) {
    final var profileStatus = mentor.getProfileStatus();
    final var skills = mentor.getSkills();
    jdbc.update(
        SQL_INSERT_MENTOR,
        memberId,
        profileStatus.getStatusId(),
        mentor.getBio(),
        skills.yearsExperience(),
        String.join(",", mentor.getSpokenLanguages()),
        true,
        mentor.getCalendlyLink(),
        mentor.getAcceptMale(),
        mentor.getAcceptPromotion(),
        mentor.getMeetingLink());
  }

  /**
   * Updates an existing Mentor in the database, including related skills and mentee section. An
   * existing mentee section will be deleted and a new one inserted.
   */
  private void updateMentor(final Mentor mentor, final Long mentorId) {
    updateMentorDetails(mentor, mentorId);
    mentorMapper.updateMentor(mentor, mentorId);
  }

  private void updateMentorDetails(final Mentor mentor, final Long mentorId) {
    final var skills = mentor.getSkills();
    jdbc.update(
        UPDATE_MENTOR_SQL,
        mentor.getProfileStatus().getStatusId(),
        mentor.getBio(),
        skills.yearsExperience(),
        String.join(",", mentor.getSpokenLanguages()),
        true,
        mentor.getCalendlyLink(),
        mentor.getAcceptMale(),
        mentor.getAcceptPromotion(),
        mentor.getMeetingLink(),
        mentorId);
  }
}
