package com.wcc.platform.repository;

import com.wcc.platform.domain.resource.MemberProfilePicture;
import java.util.Optional;
import java.util.UUID;

/** Repository interface for managing Member's profile picture. */
public interface MemberProfilePictureRepository extends CrudRepository<MemberProfilePicture, UUID> {

  /**
   * Find a Member's profile picture by email.
   *
   * @param memberId the mentor's email
   * @return an Optional containing the mentor's profile picture, or empty if not found
   */
  Optional<MemberProfilePicture> findByMemberId(Long memberId);

  /**
   * Links a profile picture to a member only if the member has none yet.
   *
   * <p>Unlike {@link #create}, a concurrent writer that already linked a picture does not cause a
   * unique-constraint error, so the surrounding transaction stays usable.
   *
   * @param profilePicture the profile picture link to insert
   * @return {@code true} if the link was inserted, {@code false} if the member already had one
   */
  boolean createIfAbsent(MemberProfilePicture profilePicture);

  /**
   * Delete Member profile picture by the associated member ID.
   *
   * @param memberId the ID of the resource
   */
  void deleteByMemberId(Long memberId);
}
