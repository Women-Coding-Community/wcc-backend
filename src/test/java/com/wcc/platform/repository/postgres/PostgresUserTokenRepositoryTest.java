package com.wcc.platform.repository.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.wcc.platform.domain.auth.UserToken;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Tests for {@link PostgresUserTokenRepository} against an embedded H2 database in PostgreSQL mode,
 * so the SQL and row mapping used by {@code findByToken} are exercised without a running Postgres.
 */
class PostgresUserTokenRepositoryTest {

  private PostgresUserTokenRepository repository;

  @BeforeEach
  void setUp() {
    final DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
    final JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    jdbc.execute(
        "CREATE TABLE user_tokens (token VARCHAR(255) PRIMARY KEY, user_id INT NOT NULL,"
            + " issued_at TIMESTAMP WITH TIME ZONE NOT NULL,"
            + " expires_at TIMESTAMP WITH TIME ZONE NOT NULL,"
            + " revoked BOOLEAN NOT NULL DEFAULT FALSE)");
    repository = new PostgresUserTokenRepository(jdbc);
  }

  private UserToken buildToken(
      final String token, final OffsetDateTime expiresAt, final boolean revoked) {
    return UserToken.builder()
        .token(token)
        .userId(7)
        .issuedAt(OffsetDateTime.now().minusHours(2))
        .expiresAt(expiresAt)
        .revoked(revoked)
        .build();
  }

  @Test
  @DisplayName(
      "Given an expired, non-revoked token, when finding by token, then the stored token is returned")
  void shouldReturnExpiredTokenWhenFindingByToken() {
    final OffsetDateTime expiresAt =
        OffsetDateTime.now().minusHours(1).truncatedTo(ChronoUnit.MICROS);
    repository.create(buildToken("expired-token", expiresAt, false));

    final Optional<UserToken> result = repository.findByToken("expired-token");

    assertThat(result).isPresent();
    assertThat(result.get().getToken()).isEqualTo("expired-token");
    assertThat(result.get().getUserId()).isEqualTo(7);
    assertThat(result.get().isRevoked()).isFalse();
    assertThat(result.get().getExpiresAt().toInstant()).isEqualTo(expiresAt.toInstant());
  }

  @Test
  @DisplayName(
      "Given a valid, non-revoked token, when finding by token, then the stored token is returned")
  void shouldReturnValidTokenWhenFindingByToken() {
    repository.create(buildToken("valid-token", OffsetDateTime.now().plusHours(1), false));

    final Optional<UserToken> result = repository.findByToken("valid-token");

    assertThat(result).isPresent();
    assertThat(result.get().getToken()).isEqualTo("valid-token");
  }

  @Test
  @DisplayName(
      "Given a revoked expired token, when finding by token, then no token is returned")
  void shouldReturnEmptyWhenTokenIsRevoked() {
    repository.create(buildToken("revoked-token", OffsetDateTime.now().minusHours(1), true));

    assertThat(repository.findByToken("revoked-token")).isEmpty();
  }

  @Test
  @DisplayName("Given an unknown token, when finding by token, then no token is returned")
  void shouldReturnEmptyWhenTokenIsUnknown() {
    assertThat(repository.findByToken("unknown-token")).isEmpty();
  }
}
