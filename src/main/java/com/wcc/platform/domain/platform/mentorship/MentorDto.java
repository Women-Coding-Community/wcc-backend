package com.wcc.platform.domain.platform.mentorship;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.wcc.platform.domain.cms.attributes.Country;
import com.wcc.platform.domain.cms.attributes.Image;
import com.wcc.platform.domain.cms.attributes.PronounCategory;
import com.wcc.platform.domain.cms.pages.mentorship.FeedbackSection;
import com.wcc.platform.domain.cms.pages.mentorship.MenteeSection;
import com.wcc.platform.domain.exceptions.InvalidMentorException;
import com.wcc.platform.domain.platform.SocialNetwork;
import com.wcc.platform.domain.platform.member.MemberDto;
import com.wcc.platform.domain.platform.member.ProfileStatus;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.domain.resource.MentorResource;
import io.micrometer.common.util.StringUtils;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import org.springframework.util.CollectionUtils;
import org.springframework.validation.annotation.Validated;

/** Represents the mentor members of the community. */
@Getter
@EqualsAndHashCode(callSuper = true)
@ToString
@NoArgsConstructor
@Validated
@SuperBuilder(builderMethodName = "mentorDtoBuilder")
@SuppressWarnings("PMD.ImmutableField")
public class MentorDto extends MemberDto {

  /**
   * Read-only for API: client cannot set this; server always uses PENDING on create/retains on
   * update.
   */
  @JsonProperty(access = JsonProperty.Access.READ_ONLY)
  private ProfileStatus profileStatus;

  private String pronouns;
  private PronounCategory pronounCategory;
  private Skills skills;
  private List<String> spokenLanguages;
  private String bio;
  private MenteeSection menteeSection;
  private FeedbackSection feedbackSection;
  private MentorResource resources;
  private String calendlyLink;
  private Boolean acceptMale;
  private Boolean acceptPromotion;
  private Boolean isWomen;
  private String meetingLink;

  /** Mentor Builder. */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public MentorDto(
      final Long id,
      @NotBlank final String fullName,
      @NotBlank final String position,
      @NotBlank @Email final String email,
      @NotBlank final String slackDisplayName,
      @NotNull final Country country,
      @NotBlank final String city,
      final String companyName,
      final List<Image> images,
      final List<SocialNetwork> network,
      final String pronouns,
      final PronounCategory pronounCategory,
      final ProfileStatus profileStatus,
      @NotEmpty final List<String> spokenLanguages,
      @NotBlank final String bio,
      @NotNull final Skills skills,
      @NotNull final MenteeSection menteeSection,
      final FeedbackSection feedbackSection,
      final MentorResource resources,
      final Boolean isWomen,
      final String calendlyLink,
      final Boolean acceptMale,
      final Boolean acceptPromotion,
      final String meetingLink) {
    super(
        id,
        fullName,
        position,
        email,
        slackDisplayName,
        country,
        city,
        companyName,
        List.of(MemberType.MENTOR),
        images,
        network,
        pronouns,
        pronounCategory,
        isWomen);
    this.skills = skills;
    this.spokenLanguages = spokenLanguages;
    this.bio = bio;
    this.menteeSection = menteeSection;
    this.feedbackSection = feedbackSection;
    this.resources = resources;
    this.profileStatus = profileStatus;
    this.pronouns = pronouns;
    this.pronounCategory = pronounCategory;
    this.calendlyLink = calendlyLink;
    this.acceptMale = acceptMale;
    this.acceptPromotion = acceptPromotion;
    this.isWomen = isWomen;
    this.meetingLink = meetingLink;
  }

  /**
   * Converts this DTO to a Mentor for create. Id is null; profile status is set to PENDING (any
   * value in the DTO is ignored).
   *
   * @return Mentor for create, with profileStatus PENDING
   */
  public Mentor toMentor() {
    return Mentor.mentorBuilder()
        .id(null)
        .fullName(getFullName())
        .position(getPosition())
        .email(getEmail())
        .slackDisplayName(getSlackDisplayName())
        .country(getCountry())
        .city(getCity())
        .companyName(getCompanyName())
        .images(getImages() != null ? getImages() : List.of())
        .network(getNetwork() != null ? getNetwork() : List.of())
        .profileStatus(ProfileStatus.PENDING)
        .pronouns(getPronouns())
        .pronounCategory(getPronounCategory())
        .spokenLanguages(getSpokenLanguages() != null ? getSpokenLanguages() : List.of())
        .bio(getBio())
        .skills(getSkills())
        .menteeSection(getMenteeSection())
        .feedbackSection(getFeedbackSection())
        .resources(getResources())
        .isWomen(getIsWomen())
        .calendlyLink(getCalendlyLink())
        .acceptMale(getAcceptMale())
        .acceptPromotion(getAcceptPromotion())
        .meetingLink(getMeetingLink())
        .build();
  }

  /**
   * Merges this DTO with an existing Mentor entity. Non-null/non-blank DTO values override existing
   * values; otherwise existing values are retained. Profile status is never taken from the DTO so
   * clients cannot change it via update; only the accept (or other status) endpoints can change it.
   *
   * @param mentor the existing mentor to merge with
   * @return merged Mentor with updated fields
   */
  public Mentor merge(final Mentor mentor) {
    if (mentor == null) {
      throw new InvalidMentorException("Cannot merge with null mentor");
    }

    return Mentor.mentorBuilder()
        .id(mentor.getId())
        .fullName(mergeString(this.getFullName(), mentor.getFullName()))
        .position(mergeString(this.getPosition(), mentor.getPosition()))
        .email(mergeString(this.getEmail(), mentor.getEmail()))
        .slackDisplayName(mergeString(this.getSlackDisplayName(), mentor.getSlackDisplayName()))
        .city(mergeString(this.getCity(), mentor.getCity()))
        .companyName(mergeString(this.getCompanyName(), mentor.getCompanyName()))
        .country(mergeNullable(this.getCountry(), mentor.getCountry()))
        .profileStatus(mentor.getProfileStatus())
        .pronouns(mergeString(this.getPronouns(), mentor.getPronouns()))
        .pronounCategory(mergeNullable(this.getPronounCategory(), mentor.getPronounCategory()))
        .bio(mergeString(this.getBio(), mentor.getBio()))
        .skills(mergeNullable(this.getSkills(), mentor.getSkills()))
        .menteeSection(mergeNullable(this.getMenteeSection(), mentor.getMenteeSection()))
        .feedbackSection(mergeNullable(this.getFeedbackSection(), mentor.getFeedbackSection()))
        .resources(mergeNullable(this.getResources(), mentor.getResources()))
        .network(mergeCollection(this.getNetwork(), mentor.getNetwork()))
        .spokenLanguages(mergeCollection(this.getSpokenLanguages(), mentor.getSpokenLanguages()))
        .images(mergeCollection(this.getImages(), mentor.getImages()))
        .isWomen(mergeNullable(this.getIsWomen(), mentor.getIsWomen()))
        .calendlyLink(mergeString(this.getCalendlyLink(), mentor.getCalendlyLink()))
        .acceptMale(mergeNullable(this.getAcceptMale(), mentor.getAcceptMale()))
        .acceptPromotion(mergeNullable(this.getAcceptPromotion(), mentor.getAcceptPromotion()))
        .meetingLink(mergeString(this.getMeetingLink(), mentor.getMeetingLink()))
        .memberTypes(
            mentor.getMemberTypes() != null && !mentor.getMemberTypes().isEmpty()
                ? mentor.getMemberTypes()
                : List.of(MemberType.MENTOR))
        .build();
  }

  /**
   * Returns a copy of this DTO with the given feedback section attached.
   *
   * @param section feedback section to attach
   * @return MentorDto copy with updated feedbackSection, or this instance when section is null
   */
  public MentorDto withFeedbackSection(final FeedbackSection section) {
    if (section == null) {
      return this;
    }
    return MentorDto.mentorDtoBuilder()
        .id(getId())
        .fullName(getFullName())
        .position(getPosition())
        .email(getEmail())
        .slackDisplayName(getSlackDisplayName())
        .country(getCountry())
        .city(getCity())
        .companyName(getCompanyName())
        .memberTypes(getMemberTypes())
        .images(getImages())
        .network(getNetwork())
        .profileStatus(profileStatus)
        .pronouns(pronouns)
        .pronounCategory(pronounCategory)
        .isWomen(isWomen)
        .skills(skills)
        .spokenLanguages(spokenLanguages)
        .bio(bio)
        .menteeSection(menteeSection)
        .feedbackSection(section)
        .resources(resources)
        .calendlyLink(calendlyLink)
        .acceptMale(acceptMale)
        .acceptPromotion(acceptPromotion)
        .meetingLink(meetingLink)
        .build();
  }

  private String mergeString(final String candidate, final String existing) {
    return StringUtils.isNotBlank(candidate) ? candidate : existing;
  }

  private <T> T mergeNullable(final T candidate, final T existing) {
    return candidate != null ? candidate : existing;
  }

  private <T> List<T> mergeCollection(final List<T> candidate, final List<T> existing) {
    if (!CollectionUtils.isEmpty(candidate)) {
      return candidate;
    }
    return existing != null ? existing : List.of();
  }
}
