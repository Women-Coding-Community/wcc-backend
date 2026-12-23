package com.wcc.platform.repository.postgres;

import com.wcc.platform.configuration.EvictMentorshipCaches;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.postgres.component.MemberMapper;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Implementation of the MembersRepository interface for managing Member entities using PostgreSQL
 * as the data source. This class interacts with the database using SQL queries and maps the result
 * sets to Member objects with the help of MemberMapper.
 */
@Repository
@Primary
@RequiredArgsConstructor
public class PostgresMemberRepository implements MemberRepository {

  public static final String MEMBER_ID_COLUMN = "member_id";

  private static final String DELETE_SQL = "DELETE FROM members WHERE id = ?";
  private static final String DELETE_BY_SQL = "DELETE FROM members WHERE email = ?";
  private static final String SELECT_BY_EMAIL = "SELECT * FROM members WHERE email = ?";
  private static final String SELECT_BY_ID = "SELECT * FROM members WHERE id = ?";
  private static final String COUNT_BY_ID = "SELECT count(1) FROM members WHERE id = ?";
  private static final String LOCK_BY_ID = "SELECT id FROM members WHERE id = ? FOR UPDATE";
  private static final String SELECT_ALL_MEMBERS = "SELECT * FROM members";

  private final JdbcTemplate jdbc;
  private final MemberMapper memberMapper;

  @Override
  @EvictMentorshipCaches
  public Member create(final Member entity) {
    final Long memberId = memberMapper.addMember(entity);

    return findById(memberId).orElseThrow();
  }

  @Override
  public Optional<Member> findByEmail(final String email) {
    return jdbc.query(
        SELECT_BY_EMAIL,
        rs -> {
          if (rs.next()) {
            return Optional.of(memberMapper.mapRowToMember(rs));
          }
          return Optional.empty();
        },
        email.toLowerCase(Locale.ENGLISH));
  }

  @Override
  public Long findIdByEmail(final String email) {
    return jdbc.query(
        "SELECT id FROM members WHERE email = ?",
        rs -> {
          if (rs.next()) {
            return rs.getLong("id");
          }
          return null;
        },
        email.toLowerCase(Locale.ENGLISH));
  }

  @Override
  public List<String> findEmails(final List<Long> memberIds) {
    if (memberIds == null || memberIds.isEmpty()) {
      return List.of();
    }
    final String placeholders = String.join(",", Collections.nCopies(memberIds.size(), "?"));
    final String sql = "SELECT email FROM members WHERE id IN (" + placeholders + ")";
    return jdbc.query(sql, (rs, rowNum) -> rs.getString("email"), memberIds.toArray());
  }

  @Override
  public Optional<Member> findById(final Long id) {
    return jdbc.query(
        SELECT_BY_ID,
        rs -> {
          if (rs.next()) {
            return Optional.of(memberMapper.mapRowToMember(rs));
          }
          return Optional.empty();
        },
        id);
  }

  @Override
  public List<Member> getAll() {
    return jdbc.query(SELECT_ALL_MEMBERS, (rs, rowNum) -> memberMapper.mapRowToMember(rs));
  }

  @Override
  @EvictMentorshipCaches
  public Member update(final Long id, final Member member) {
    memberMapper.updateMember(member, id);
    return findById(id).orElseThrow();
  }

  @Override
  @EvictMentorshipCaches
  public void deleteById(final Long memberId) {
    jdbc.update(DELETE_SQL, memberId);
  }

  @Override
  @EvictMentorshipCaches
  public void deleteByEmail(final String email) {
    jdbc.update(DELETE_BY_SQL, email.toLowerCase(Locale.ENGLISH));
  }

  @Override
  public boolean existsById(final Long id) {
    return jdbc.queryForObject(COUNT_BY_ID, Integer.class, id).equals(1);
  }

  @Override
  public boolean lockById(final Long memberId) {
    return !jdbc.queryForList(LOCK_BY_ID, Long.class, memberId).isEmpty();
  }
}
