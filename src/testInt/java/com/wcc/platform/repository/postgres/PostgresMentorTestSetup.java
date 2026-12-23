package com.wcc.platform.repository.postgres;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wcc.platform.domain.platform.mentorship.Mentor;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.MentorRepository;
import com.wcc.platform.repository.postgres.mentorship.PostgresMentorRepository;

/** Interface for default setup operations for Postgres repositories. */
public interface PostgresMentorTestSetup {

  default void deleteMentor(
      final Mentor mentor,
      final MentorRepository repository,
      final MemberRepository memberRepository) {
    memberRepository.deleteByEmail(mentor.getEmail());
    repository.deleteById(mentor.getId());
  }

  /**
   * Tests basic CRUD (Create, Read, Update, Delete) operations for the Mentor entity using the
   * provided repository implementations.
   */
  default void executeMentorCrud(
      final Mentor mentor,
      final PostgresMentorRepository repository,
      final PostgresMemberRepository memberRepository) {
    var mentorCreated = repository.create(mentor);

    assertNotNull(mentorCreated, "Should return mentorCreated mentorCreated");
    assertNotNull(mentorCreated.getId(), "Created mentorCreated must have an id");

    var found = repository.findById(mentorCreated.getId());
    assertTrue(found.isPresent(), "Should find mentorCreated mentorCreated by id");

    var mentorFound = found.get();
    assertEquals(mentor.getEmail(), mentorFound.getEmail(), "Email must match");
    assertEquals(
        mentor.getProfileStatus(), mentorFound.getProfileStatus(), "Profile status must match");

    var search = repository.findByEmail(mentor.getEmail());
    assertTrue(search.isPresent(), "Should find mentorCreated mentorCreated by email");

    final Long mentorId = mentorCreated.getId();
    repository.deleteById(mentorId);
    assertTrue(repository.findById(mentorId).isEmpty());

    memberRepository.deleteById(mentorId);
    assertTrue(memberRepository.findById(mentorId).isEmpty());
  }
}
