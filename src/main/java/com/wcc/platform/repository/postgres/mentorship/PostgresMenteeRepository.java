package com.wcc.platform.repository.postgres.mentorship;

import com.wcc.platform.configuration.CacheConfig;
import com.wcc.platform.configuration.EvictMentorshipCaches;
import com.wcc.platform.domain.cms.attributes.MentorshipFocusArea;
import com.wcc.platform.domain.exceptions.MenteeNotSavedException;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.MatchStatus;
import com.wcc.platform.domain.platform.mentorship.Mentee;
import com.wcc.platform.domain.platform.mentorship.Skills;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MenteeRepository;
import com.wcc.platform.repository.postgres.component.MemberMapper;
import com.wcc.platform.repository.postgres.component.MenteeMapper;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class PostgresMenteeRepository implements MenteeRepository {
  private static final String SQL_GET_BY_ID = "SELECT * FROM mentees WHERE mentee_id = ?";
  private static final String SQL_DELETE_BY_ID = "DELETE FROM mentees WHERE mentee_id = ?";
  private static final String SELECT_ALL_MENTEES = "SELECT * FROM mentees";
  private static final String SELECT_BY_STATUS =
      "SELECT * FROM mentees WHERE mentees_profile_status = ?";
  private static final String SQL_SET_STATUS =
      "UPDATE mentees SET mentees_profile_status = ? WHERE mentee_id = ?";
  private static final String SEL_MENTEES_BY_ID =
      "SELECT * FROM mentees WHERE mentee_id IN (:mentee_ids)";
  private static final String SQL_INSERT_MENTEE =
      "INSERT INTO mentees (mentee_id, mentees_profile_status, bio, years_experience, "
          + "spoken_languages, available_hs_month) VALUES (?, ?, ?, ?, ?, ?)";
  private static final String SQL_PROG_LANG_INSERT =
      "INSERT INTO mentee_languages (mentee_id, language_id, proficiency_level_id) VALUES (?, ?, ?)";
  private static final String SQL_TECH_AREAS_INSERT =
      "INSERT INTO mentee_technical_areas (mentee_id, technical_area_id, proficiency_level_id) VALUES (?, ?, ?)";
  private static final String INSERT_FOCUS_AREAS =
      "INSERT INTO mentee_mentorship_focus_areas (mentee_id, focus_area_id) VALUES (?, ?)";
  private static final String SQL_UPDATE_MENTEE =
      "UPDATE mentees SET mentees_profile_status = ?, bio = ?, years_experience = ?, "
          + "spoken_languages = ?, available_hs_month = ? WHERE mentee_id = ?";
  private static final String SQL_DELETE_TECH_AREAS =
      "DELETE FROM mentee_technical_areas WHERE mentee_id = ?";
  private static final String SQL_DELETE_LANGUAGES =
      "DELETE FROM mentee_languages WHERE mentee_id = ?";
  private static final String DELETE_FOCUS_AREAS =
      "DELETE FROM mentee_mentorship_focus_areas WHERE mentee_id = ?";
  private static final String SQL_UNMATCHED_MENTEES =
      "SELECT m.* FROM mentees m "
          + "LEFT JOIN mentorship_matches mm ON m.mentee_id = mm.mentee_id "
          + "AND mm.cycle_id = ? AND mm.match_status = ?::match_status "
          + "WHERE m.mentees_profile_status = ? "
          + "GROUP BY m.mentee_id HAVING COUNT(mm.match_id) = 0";

  private final JdbcTemplate jdbc;
  private final MenteeMapper menteeMapper;
  private final MemberMapper memberMapper;
  private final MemberRepository memberRepository;
  private final Validator validator;
  private final NamedParameterJdbcTemplate paramJdbcTemplate;

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentee create(final Mentee mentee) {
    validate(mentee);

    final Long memberId;
    if (mentee.getId() != null && memberRepository.findById(mentee.getId()).isPresent()) {
      memberId = mentee.getId();
      memberMapper.updateMember(mentee, memberId);
    } else {
      memberId = memberMapper.addMember(mentee);
    }

    final var existing = findById(memberId);
    if (existing.isEmpty()) {
      insertMenteeDetails(mentee, memberId);
    } else {
      final var profileStatus =
          mentee.getProfileStatus() != null
              ? mentee.getProfileStatus()
              : existing.get().getProfileStatus();
      updateMenteeDetails(mentee, memberId, profileStatus);
    }

    jdbc.update(SQL_DELETE_TECH_AREAS, memberId);
    jdbc.update(SQL_DELETE_LANGUAGES, memberId);
    jdbc.update(DELETE_FOCUS_AREAS, memberId);

    insertTechnicalAreas(mentee.getSkills(), memberId);
    insertLanguages(mentee.getSkills(), memberId);
    insertMentorshipFocusAreas(mentee.getSkills(), memberId);

    return findById(memberId)
        .orElseThrow(
            () -> new MenteeNotSavedException("Unable to save mentee " + mentee.getEmail()));
  }

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentee update(final Long id, final Mentee mentee) {
    validate(mentee);
    memberMapper.updateMember(mentee, id);

    final var profileStatus =
        mentee.getProfileStatus() != null
            ? mentee.getProfileStatus()
            : findById(id).map(Mentee::getProfileStatus).orElse(ProfileStatus.PENDING);
    updateMenteeDetails(mentee, id, profileStatus);

    jdbc.update(SQL_DELETE_TECH_AREAS, id);
    jdbc.update(SQL_DELETE_LANGUAGES, id);
    jdbc.update(DELETE_FOCUS_AREAS, id);

    insertTechnicalAreas(mentee.getSkills(), id);
    insertLanguages(mentee.getSkills(), id);
    insertMentorshipFocusAreas(mentee.getSkills(), id);

    return findById(id)
        .orElseThrow(() -> new MenteeNotSavedException("Unable to update mentee " + id));
  }

  private void validate(final Mentee mentee) {
    final var violations = validator.validate(mentee);
    if (!violations.isEmpty()) {
      throw new ConstraintViolationException(violations);
    }
  }

  @Override
  public Optional<Mentee> findById(final Long menteeId) {
    return jdbc.query(
        SQL_GET_BY_ID,
        rs -> {
          if (rs.next()) {
            return Optional.of(menteeMapper.mapRowToMentee(rs));
          }
          return Optional.empty();
        },
        menteeId);
  }

  @Override
  public List<Mentee> getAll() {
    return jdbc.query(SELECT_ALL_MENTEES, (rs, rowNum) -> menteeMapper.mapRowToMentee(rs));
  }

  @Override
  public List<Mentee> findAllById(final List<Long> menteeIds) {
    final MapSqlParameterSource params = new MapSqlParameterSource();
    params.addValue("mentee_ids", menteeIds);

    return paramJdbcTemplate.query(
        SEL_MENTEES_BY_ID, params, (rs, rowNum) -> menteeMapper.mapRowToMentee(rs));
  }

  @Override
  @EvictMentorshipCaches
  public void deleteById(final Long menteeId) {
    jdbc.update(SQL_DELETE_BY_ID, menteeId);
  }

  @Override
  public List<Mentee> findByStatus(final ProfileStatus status) {
    return jdbc.query(
        SELECT_BY_STATUS, (rs, rowNum) -> menteeMapper.mapRowToMentee(rs), status.getStatusId());
  }

  @Override
  @Cacheable(value = CacheConfig.UNMATCHED_MENTEES, key = "#cycleId")
  public List<Mentee> findUnmatchedMenteesForCycle(final Long cycleId) {
    return jdbc.query(
        SQL_UNMATCHED_MENTEES,
        (rs, rowNum) -> menteeMapper.mapRowToMentee(rs),
        cycleId,
        MatchStatus.ACTIVE.getValue(),
        ProfileStatus.ACTIVE.getStatusId());
  }

  @Override
  @Transactional
  @EvictMentorshipCaches
  public Mentee updateProfileStatus(final Long menteeId, final ProfileStatus status) {
    jdbc.update(SQL_SET_STATUS, status.getStatusId(), menteeId);
    return findById(menteeId)
        .orElseThrow(
            () -> new MenteeNotSavedException("Mentee not found after status update: " + menteeId));
  }

  private void updateMenteeDetails(
      final Mentee mentee, final Long memberId, final ProfileStatus profileStatus) {
    final var skills = mentee.getSkills();
    jdbc.update(
        SQL_UPDATE_MENTEE,
        profileStatus.getStatusId(),
        mentee.getBio(),
        skills.yearsExperience(),
        String.join(",", mentee.getSpokenLanguages()),
        mentee.getAvailableHsMonth(),
        memberId);
  }

  private void insertMenteeDetails(final Mentee mentee, final Long memberId) {
    var profileStatus = mentee.getProfileStatus();
    final var skills = mentee.getSkills();

    if (profileStatus == null) {
      profileStatus = ProfileStatus.PENDING;
    }

    jdbc.update(
        SQL_INSERT_MENTEE,
        memberId,
        profileStatus.getStatusId(),
        mentee.getBio(),
        skills.yearsExperience(),
        String.join(",", mentee.getSpokenLanguages()),
        mentee.getAvailableHsMonth());
  }

  /** Inserts technical areas for the mentee in mentee_technical_areas table. */
  private void insertTechnicalAreas(final Skills menteeSkills, final Long memberId) {
    for (final var areaProf : menteeSkills.areas()) {
      jdbc.update(
          SQL_TECH_AREAS_INSERT,
          memberId,
          areaProf.technicalArea().getTechnicalAreaId(),
          areaProf.proficiencyLevel().getLevelId());
    }
  }

  /** Inserts programming languages for a mentee in mentee_languages table. */
  private void insertLanguages(final Skills menteeSkills, final Long memberId) {
    for (final var langProf : menteeSkills.languages()) {
      jdbc.update(
          SQL_PROG_LANG_INSERT,
          memberId,
          langProf.language().getLangId(),
          langProf.proficiencyLevel().getLevelId());
    }
  }

  /** Inserts focus areas for the mentorship for a mentee in mentee_mentorship_focus_areas table. */
  private void insertMentorshipFocusAreas(final Skills menteeSkills, final Long memberId) {
    for (final MentorshipFocusArea focus : menteeSkills.mentorshipFocus()) {
      jdbc.update(INSERT_FOCUS_AREAS, memberId, focus.getFocusId());
    }
  }
}
