package com.wcc.platform.repository.postgres;

import static com.wcc.platform.factories.SetupMentorFactories.createMentorTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.repository.postgres.component.MemberMapper;
import com.wcc.platform.repository.postgres.component.MentorMapper;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorRepository;
import jakarta.validation.Validator;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/** Test class for PostgresMentorRepository. */
class PostgresMentorRepositoryTest {
  private JdbcTemplate jdbc;
  private MemberMapper memberMapper;
  private MentorMapper mentorMapper;
  private PostgresMentorRepository repository;

  @BeforeEach
  void setup() {
    jdbc = mock(JdbcTemplate.class);
    mentorMapper = mock(MentorMapper.class);
    memberMapper = mock(MemberMapper.class);
    var validator = mock(Validator.class);
    when(validator.validate(any())).thenReturn(Collections.emptySet());
    repository =
        spy(
            new PostgresMentorRepository(
                jdbc,
                mentorMapper,
                memberMapper,
                mock(com.wcc.platform.repository.MemberRepository.class),
                validator));
  }

  @Test
  void testFindByEmailMentor() throws Exception {
    String email = "a@b.com";
    Mentor mapped = mock(Mentor.class);
    when(mentorMapper.mapRowToMentor(any(ResultSet.class))).thenReturn(mapped);
    when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(email)))
        .thenAnswer(
            invocation -> {
              ResultSetExtractor<?> extractor = invocation.getArgument(1);
              ResultSet resultSet = mock(ResultSet.class);
              when(resultSet.next()).thenReturn(true);
              return extractor.extractData(resultSet);
            });

    Optional<Mentor> opt = repository.findByEmail(email);

    assertTrue(opt.isPresent() && opt.get() == mapped);
    verify(mentorMapper).mapRowToMentor(any(ResultSet.class));
  }

  @Test
  void testFindIdByEmail() {
    String email = "x@y.com";
    long expectedId = 42L;

    when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq(email)))
        .thenAnswer(
            invocation -> {
              ResultSetExtractor<?> extractor = invocation.getArgument(1);
              ResultSet resultSet = mock(ResultSet.class);
              when(resultSet.next()).thenReturn(true);
              when(resultSet.getLong("mentor_id")).thenReturn(expectedId);
              return extractor.extractData(resultSet);
            });

    Long mentorId = repository.findIdByEmail(email);

    assertEquals(expectedId, mentorId);
  }

  @Test
  @DisplayName(
      "Given a mixed-case email, when finding a mentor by email, then the lowercased email is"
          + " used for the lookup")
  void shouldLowercaseEmailWhenFindingMentorByEmail() throws Exception {
    String mixedCaseEmail = "A@B.COM";
    Mentor mapped = mock(Mentor.class);
    when(mentorMapper.mapRowToMentor(any(ResultSet.class))).thenReturn(mapped);
    when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq("a@b.com")))
        .thenAnswer(
            invocation -> {
              ResultSetExtractor<?> extractor = invocation.getArgument(1);
              ResultSet resultSet = mock(ResultSet.class);
              when(resultSet.next()).thenReturn(true);
              return extractor.extractData(resultSet);
            });

    Optional<Mentor> opt = repository.findByEmail(mixedCaseEmail);

    assertThat(opt).contains(mapped);
  }

  @Test
  @DisplayName(
      "Given a mixed-case email, when finding a mentor id by email, then the lowercased email is"
          + " used for the lookup")
  void shouldLowercaseEmailWhenFindingMentorIdByEmail() {
    String mixedCaseEmail = "X@Y.COM";
    long expectedId = 42L;

    when(jdbc.query(anyString(), any(ResultSetExtractor.class), eq("x@y.com")))
        .thenAnswer(
            invocation -> {
              ResultSetExtractor<?> extractor = invocation.getArgument(1);
              ResultSet resultSet = mock(ResultSet.class);
              when(resultSet.next()).thenReturn(true);
              when(resultSet.getLong("mentor_id")).thenReturn(expectedId);
              return extractor.extractData(resultSet);
            });

    Long mentorId = repository.findIdByEmail(mixedCaseEmail);

    assertThat(mentorId).isEqualTo(expectedId);
  }

  @Test
  void testCreate() {
    var mentor = createMentorTest();
    when(memberMapper.addMember(any())).thenReturn(1L);
    doNothing().when(mentorMapper).addMentor(any(), eq(1L));
    doReturn(Optional.of(mentor)).when(repository).findById(1L);

    Mentor result = repository.create(mentor);

    assertNotNull(result);
    assertEquals("Mentor bio", result.getBio());
  }

  @Test
  @DisplayName(
      "Given all mentors are requested, when querying them, then results are ordered by mentor id")
  void shouldOrderAllMentorsByIdForStableListing() {
    repository.getAll();

    verify(jdbc)
        .query(
            eq("SELECT * FROM mentors ORDER BY mentor_id"),
            any(org.springframework.jdbc.core.RowMapper.class));
  }

  @Test
  @DisplayName(
      "Given active mentors are requested, when querying them, then the SQL orders results by mentor id so edits do not reorder the list")
  void shouldOrderAvailableMentorsByIdForStableListing() {
    repository.findAvailableMentors(ProfileStatus.ACTIVE);

    var sqlCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(jdbc)
        .query(
            sqlCaptor.capture(),
            any(org.springframework.jdbc.core.RowMapper.class),
            any(Object.class));

    assertThat(sqlCaptor.getValue()).contains("ORDER BY mentor_id");
  }

  @Test
  void testDeleteById() {
    long mentorId = 7L;
    repository.deleteById(mentorId);

    verify(jdbc).update("DELETE FROM mentors WHERE mentor_id = ?", mentorId);
  }

  @Test
  void testUpdateMentor() {
    Mentor updatedMentor = createMentorTest();

    doNothing().when(mentorMapper).updateMentor(any(), anyLong());
    doReturn(Optional.of(updatedMentor)).when(repository).findById(1L);

    Mentor result = repository.update(1L, updatedMentor);

    assertNotNull(result);
    assertEquals("Mentor bio", result.getBio());
  }

  @Test
  void testUpdateNonExistentMentor() {
    Mentor updatedMentor = createMentorTest();

    doNothing().when(mentorMapper).updateMentor(any(), eq(2L));
    doReturn(Optional.empty()).when(repository).findById(2L);

    assertThrows(
        com.wcc.platform.domain.exceptions.MentorNotFoundException.class,
        () -> repository.update(2L, updatedMentor));
  }

  @Test
  void testUpdateProfileStatus() {
    long mentorId = 1L;
    Mentor createdMentor = createMentorTest();

    doReturn(Optional.of(createdMentor)).when(repository).findById(mentorId);

    Mentor result = repository.updateProfileStatus(mentorId, ProfileStatus.ACTIVE);

    verify(jdbc)
        .update(
            "UPDATE mentors SET profile_status = ? WHERE mentor_id = ?",
            ProfileStatus.ACTIVE.getStatusId(),
            mentorId);
    assertNotNull(result);
  }

  @Test
  void testUpdateToRejected() {
    long mentorId = 1L;
    String rejectionReason = "Not a good fit at this time";
    Mentor rejectedMentor = createMentorTest();

    doReturn(Optional.of(rejectedMentor)).when(repository).findById(mentorId);

    Mentor result = repository.updateToRejected(mentorId, ProfileStatus.REJECTED, rejectionReason);

    verify(jdbc)
        .update(
            "UPDATE mentors SET profile_status = ?, rejection_reason = ? WHERE mentor_id = ?",
            ProfileStatus.REJECTED.getStatusId(),
            rejectionReason,
            mentorId);
    assertNotNull(result);
  }
}
