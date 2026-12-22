package com.wcc.platform.repository.postgres.component;

import static com.wcc.platform.repository.postgres.constants.MemberConstants.COLUMN_MEMBER_ID;
import static com.wcc.platform.repository.postgres.constants.MemberConstants.COL_WOMEN;

import com.wcc.platform.domain.cms.attributes.Country;
import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.ImageType;
import com.wcc.platform.domain.cms.attributes.PronounCategory;
import com.wcc.platform.domain.platform.SocialNetwork;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.resource.GoogleDriveImageUrl;
import com.wcc.platform.domain.resource.MemberProfilePicture;
import com.wcc.platform.domain.resource.Resource;
import com.wcc.platform.repository.postgres.PostgresCountryRepository;
import com.wcc.platform.repository.postgres.PostgresMemberMemberTypeRepository;
import com.wcc.platform.repository.postgres.PostgresMemberProfilePictureRepository;
import com.wcc.platform.repository.postgres.PostgresSocialNetworkRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * The MemberMapper is responsible for managing database operations related to members. It provides
 * methods for mapping, adding, updating, and enhancing member data with associated types, images,
 * social networks, and country information.
 */
@Component
@RequiredArgsConstructor
public class MemberMapper {
  private static final String INSERT =
      "INSERT INTO members (full_name, slack_name, position, company_name, email, city, "
          + "country_id, status_id, bio, years_experience, spoken_language, pronouns, pronoun_category_id, "
          + COL_WOMEN
          + ") "
          + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, ?, ?, ?)";
  private static final String UPDATE_SQL =
      "UPDATE members SET full_name = ?, slack_name = ?, position = ?, "
          + "company_name = ?, email = ?, city = ?, country_id = ?, pronouns = ?, pronoun_category_id = ?, "
          + COL_WOMEN
          + " = ? "
          + "WHERE id = ?";

  private final JdbcTemplate jdbc;
  private final PostgresCountryRepository countryRepository;
  private final PostgresMemberMemberTypeRepository memberTypeRepo;
  private final PostgresSocialNetworkRepository socialNetworkRepo;
  private final PostgresMemberProfilePictureRepository profilePictureRepo;

  /** Mapper method to convert ResultSet to Member object. */
  public Member mapRowToMember(final ResultSet rs) throws SQLException {
    final Long memberId = rs.getLong("id");
    final Country country = countryRepository.findById(rs.getLong("country_id")).orElse(null);
    final List<MemberType> memberTypes = memberTypeRepo.findByMemberId(memberId);
    final List<Image> images =
        profilePictureRepo
            .findByMemberId(memberId)
            .map(MemberProfilePicture::getResource)
            .map(this::convertResourceToImage)
            .stream()
            .toList();
    final List<SocialNetwork> networks = socialNetworkRepo.findByMemberId(memberId);

    final String pronouns = rs.getString("pronouns");
    final int pronounCategoryId = rs.getInt("pronoun_category_id");
    final PronounCategory pronounCategory =
        pronounCategoryId > 0 ? PronounCategory.fromId(pronounCategoryId) : null;

    return Member.builder()
        .id(rs.getLong(COLUMN_MEMBER_ID))
        .fullName(rs.getString("full_name"))
        .position(rs.getString("position"))
        .email(rs.getString("email"))
        .slackDisplayName(rs.getString("slack_name"))
        .country(country)
        .city(rs.getString("city"))
        .companyName(rs.getString("company_name"))
        .memberTypes(memberTypes)
        .images(images)
        .network(networks)
        .pronouns(pronouns)
        .pronounCategory(pronounCategory)
        .isWomen(rs.getBoolean(COL_WOMEN))
        .build();
  }

  /** Adds a new member to the database and returns the member ID. */
  public Long addMember(final Member member) {
    final var email = member.getEmail().toLowerCase(Locale.ENGLISH);
    final var existingMemberId = findMemberIdByEmail(email);
    if (existingMemberId != null) {
      updateMember(member, existingMemberId);
      return existingMemberId;
    }

    final int defaultStatusPending = 1;
    jdbc.update(
        INSERT,
        StringUtils.trim(member.getFullName()),
        member.getSlackDisplayName(),
        member.getPosition(),
        member.getCompanyName(),
        email,
        member.getCity(),
        getCountryId(member.getCountry()),
        defaultStatusPending,
        member.getPronouns(),
        getPronounCategoryId(member.getPronounCategory()),
        member.getIsWomen());

    final var memberId =
        jdbc.query(
            "SELECT id FROM members WHERE email = ?",
            rs -> {
              if (rs.next()) {
                return rs.getLong("id");
              }
              return null;
            },
            email);

    if (memberId == null) {
      throw new IllegalStateException("Failed to retrieve member ID after insertion: " + email);
    }

    addMemberTypes(memberId, member);
    addSocialNetworks(memberId, member);

    return memberId;
  }

  private Long findMemberIdByEmail(final String email) {
    return jdbc.query(
        "SELECT id FROM members WHERE email = ?",
        rs -> {
          if (rs.next()) {
            return rs.getLong("id");
          }
          return null;
        },
        email);
  }

  /** Updates an existing member in the database. */
  @Transactional
  public void updateMember(final Member member, final Long memberId) {
    jdbc.update(
        UPDATE_SQL,
        StringUtils.trim(member.getFullName()),
        member.getSlackDisplayName(),
        member.getPosition(),
        member.getCompanyName(),
        member.getEmail().toLowerCase(Locale.ENGLISH),
        member.getCity(),
        getCountryId(member.getCountry()),
        member.getPronouns(),
        getPronounCategoryId(member.getPronounCategory()),
        member.getIsWomen(),
        memberId);

    // Update member types
    memberTypeRepo.deleteByMemberId(memberId);
    addMemberTypes(memberId, member);

    // Update social networks
    socialNetworkRepo.deleteByMemberId(memberId);
    addSocialNetworks(memberId, member);
  }

  /** Adds member types to the member. */
  private void addMemberTypes(final Long memberId, final Member member) {
    if (!CollectionUtils.isEmpty(member.getMemberTypes())) {
      member
          .getMemberTypes()
          .forEach(type -> memberTypeRepo.addMemberType(memberId, type.getTypeId()));
    }
  }

  /** Adds social networks to the member. */
  private void addSocialNetworks(final Long memberId, final Member member) {
    if (!CollectionUtils.isEmpty(member.getNetwork())) {
      member
          .getNetwork()
          .forEach(socialNetwork -> socialNetworkRepo.addSocialNetwork(memberId, socialNetwork));
    }
  }

  /** Retrieves the country ID based on the provided country or defaults to "GB". */
  private Long getCountryId(final Country country) {
    var countryCode = "GB";
    if (country != null && !StringUtils.isBlank(country.countryCode())) {
      countryCode = country.countryCode().toUpperCase(Locale.ENGLISH);
    }
    return countryRepository.findCountryIdByCode(countryCode);
  }

  /** Retrieves the pronoun category ID or null if not specified. */
  private Integer getPronounCategoryId(final PronounCategory pronounCategory) {
    return pronounCategory != null ? pronounCategory.getCategoryId() : null;
  }

  private Image convertResourceToImage(final Resource resource) {
    return new Image(
        GoogleDriveImageUrl.toBrowserLoadableUrl(resource.getDriveFileLink()),
        resource.getName().isEmpty() ? "Profile picture" : resource.getName(),
        ImageType.DESKTOP);
  }
}
