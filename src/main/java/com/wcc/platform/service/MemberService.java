package com.wcc.platform.service;

import com.wcc.platform.domain.auth.UserAccount;
import com.wcc.platform.domain.exceptions.DuplicatedMemberException;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.member.MemberDto;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.platform.type.RoleType;
import com.wcc.platform.repository.MemberRepository;
import com.wcc.platform.repository.UserAccountRepository;
import java.util.List;
import java.util.Optional;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/** Platform Service. */
@Service
@AllArgsConstructor
public class MemberService {

  private final MemberRepository memberRepository;
  private final UserAccountRepository userRepository;
  private final ProfilePictureEnricher pictureEnricher;
  private final UserProvisionService userProvisionService;

  /**
   * Save Member into storage.
   *
   * <p>Profile picture saving is now handled automatically by MemberprofilePictureEnricherAspect
   */
  public Member createMember(final Member member) {
    if (CollectionUtils.isEmpty(member.getMemberTypes())) {
      member.setMemberTypes(List.of(MemberType.MEMBER));
    }

    final Optional<Member> memberOptional = emailExists(member.getEmail());
    final var userExists = userRepository.findByEmail(member.getEmail()).isPresent();
    if (memberOptional.isPresent()) {
      throw new DuplicatedMemberException(member.getEmail());
    }
    final var createdMember = memberRepository.create(member);
    if (!userExists) {
      userProvisionService.provisionUserRole(
          createdMember.getId(), createdMember.getEmail(), RoleType.VIEWER);
    }

    return pictureEnricher.enrich(createdMember);
  }

  /**
   * Return all stored members.
   *
   * @return List of members.
   */
  public List<Member> getAllMembers() {
    final var allMembers = memberRepository.getAll();
    if (allMembers == null) {
      return List.of();
    }
    return allMembers.stream().map(pictureEnricher::enrich).toList();
  }

  /**
   * Delete a member by its unique identifier.
   *
   * @param memberId member's unique identifier
   */
  public void deleteMember(final Long memberId) {
    final var mentorId = memberRepository.findById(memberId);
    if (mentorId.isPresent()) {
      memberRepository.deleteById(memberId);
    } else {
      throw new MemberNotFoundException(memberId);
    }
  }

  /**
   * Update Member data.
   *
   * @param memberId member's unique identifier
   * @param memberDto MemberDto with updated member's data
   * @return Updated member.
   */
  public Member updateMember(final Long memberId, final MemberDto memberDto) {
    if (!memberRepository.existsById(memberId)) {
      throw new IllegalArgumentException("Member ID in DB, does not match the provided memberId");
    }

    final Optional<Member> memberOptional = memberRepository.findById(memberId);
    final var member = memberOptional.orElseThrow(() -> new MemberNotFoundException(memberId));

    final Member updatedMember = memberDto.merge(member);
    final Member result = memberRepository.update(memberId, updatedMember);
    return pictureEnricher.enrich(result);
  }

  /**
   * Return all users allowed to access the platform restrict area.
   *
   * @return List of user accounts available.
   */
  public List<UserAccount> getUsers() {
    return userRepository.findAll();
  }

  /**
   * Check that a member exists.
   *
   * @param email member's email as unique identifier
   * @return Optional with Member object or empty Optional
   */
  private Optional<Member> emailExists(final String email) {
    return memberRepository.findByEmail(email);
  }

  /**
   * Retrieves a member by ID, including their profile picture.
   *
   * @param memberId the ID of the member
   * @return an Optional containing the enriched member, or empty if not found
   */
  public Optional<Member> getMemberWithProfilePicture(final Long memberId) {
    if (memberId == null) {
      return Optional.empty();
    }

    return memberRepository.findById(memberId).map(pictureEnricher::enrich);
  }

  public Optional<Member> getMemberById(final Long memberId) {
    if (memberId == null) {
      return Optional.empty();
    }

    return memberRepository.findById(memberId);
  }
}
