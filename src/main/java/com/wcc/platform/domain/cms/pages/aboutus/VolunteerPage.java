package com.wcc.platform.domain.cms.pages.aboutus;

import com.wcc.platform.domain.cms.attributes.CommonSection;
import com.wcc.platform.domain.cms.attributes.HeroSection;
import com.wcc.platform.domain.cms.attributes.ListSection;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * CMS Volunteer page.
 *
 * @param id page identifier
 * @param heroSection hero section with the page title
 * @param section introduction section
 * @param whySection reasons to volunteer with WCC
 * @param opportunities volunteer opportunities at a glance
 * @param kickstartSection link to the volunteer pocketbook
 * @param signUpSection link to the volunteer sign-up form
 */
public record VolunteerPage(
    @NotBlank String id,
    @NotNull HeroSection heroSection,
    @NotNull CommonSection section,
    @NotNull ListSection<String> whySection,
    @NotNull ListSection<String> opportunities,
    @NotNull CommonSection kickstartSection,
    @NotNull CommonSection signUpSection) {}
