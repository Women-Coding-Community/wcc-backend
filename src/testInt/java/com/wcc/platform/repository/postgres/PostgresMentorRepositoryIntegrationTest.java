package com.wcc.platform.repository.postgres;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.factories.SetupMentorFactories;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorRepository;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Integration tests for PostgresMentorRepository using Testcontainers Postgres. */
class PostgresMentorRepositoryIntegrationTest extends DefaultDatabaseSetup
    implements PostgresMentorTestSetup {

  private Mentor mentor;

  @Autowired private PostgresMentorRepository repository;
  @Autowired private PostgresMemberRepository memberRepository;

  @BeforeEach
  void setUp() {
    mentor = SetupMentorFactories.createMentorTest(null, "Mentor 14", "mentor14@email.com");
    memberRepository.deleteByEmail(mentor.getEmail());
  }

  /** Deleting the member by email cascades to its mentor row, whatever id it was given. */
  @AfterEach
  void tearDown() {
    memberRepository.deleteByEmail(mentor.getEmail());
  }

  @Test
  void testBasicCrud() {
    executeMentorCrud(mentor, repository, memberRepository);
    assertTrue(memberRepository.findByEmail(mentor.getEmail()).isEmpty());
  }

  @Test
  void testCreateInvalidMentorThrowsException() {
    var invalidMentor =
        Mentor.mentorBuilder()
            .fullName("") // Invalid: @NotBlank
            .email("invalid-email") // Invalid: @Email
            .spokenLanguages(List.of())
            .build();

    assertThrows(ConstraintViolationException.class, () -> repository.create(invalidMentor));
  }

  @Test
  void notFoundIdByEmail() {
    assertNull(repository.findIdByEmail("mentor13@mail.com"));
  }

  @Test
  void notFoundById() {
    assertTrue(repository.findById(13L).isEmpty());
  }
}
