package com.wcc.platform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.cms.PageType;
import com.wcc.platform.domain.cms.pages.CollaboratorPage;
import com.wcc.platform.domain.cms.pages.PageMetadata;
import com.wcc.platform.domain.cms.pages.Pagination;
import com.wcc.platform.domain.cms.pages.TeamPage;
import com.wcc.platform.domain.cms.pages.aboutus.AboutUsPage;
import com.wcc.platform.domain.cms.pages.aboutus.CelebrateHerPage;
import com.wcc.platform.domain.cms.pages.aboutus.CodeOfConductPage;
import com.wcc.platform.domain.cms.pages.aboutus.PartnersPage;
import com.wcc.platform.domain.cms.pages.aboutus.VolunteerPage;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.repository.PageRepository;
import com.wcc.platform.utils.PaginationUtil;
import org.springframework.stereotype.Service;

/** CMS service responsible for simple pages. */
@Service
public class CmsAboutUsService {

  private final ObjectMapper objectMapper;
  private final PageRepository pageRepository;

  public CmsAboutUsService(final ObjectMapper objectMapper, final PageRepository pageRepository) {
    this.objectMapper = objectMapper;
    this.pageRepository = pageRepository;
  }

  /**
   * Find the Team page in DB and convert to Pojo TeamPage.
   *
   * @return Pojo TeamPage.
   */
  public TeamPage getTeam() {
    final var page = pageRepository.findById(PageType.TEAM.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), TeamPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(PageType.TEAM, TeamPage.class, objectMapper);
  }

  /**
   * Find the Collaborators page in DB and convert to Pojo CollaboratorPage.
   *
   * @return Collaborators page content.
   */
  public CollaboratorPage getCollaborator(final int currentPage, final int pageSize) {
    final var pageOptional = pageRepository.findById(PageType.COLLABORATOR.getId());

    if (pageOptional.isPresent()) {
      final CollaboratorPage page;
      try {
        page = objectMapper.convertValue(pageOptional.get(), CollaboratorPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }

      final var allCollaborators = page.collaborators();
      final var pagCollaborators =
          PaginationUtil.getPaginatedResult(allCollaborators, currentPage, pageSize);

      final Pagination paginationRecord =
          new Pagination(
              allCollaborators.size(),
              PaginationUtil.getTotalPages(allCollaborators, pageSize),
              currentPage,
              pageSize);

      return new CollaboratorPage(
          PageType.COLLABORATOR.getId(),
          new PageMetadata(paginationRecord),
          page.heroSection(),
          page.section(),
          page.contact(),
          pagCollaborators);
    }

    return pageRepository.getFallback(PageType.COLLABORATOR, CollaboratorPage.class, objectMapper);
  }

  /**
   * Find the Code of conduct page in DB and convert to Pojo CodeOfConductPage.
   *
   * @return Pojo CodeOfConductPage.
   */
  public CodeOfConductPage getCodeOfConduct() {
    final var pageOptional = pageRepository.findById(PageType.CODE_OF_CONDUCT.getId());

    if (pageOptional.isPresent()) {
      try {
        return objectMapper.convertValue(pageOptional.get(), CodeOfConductPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(
        PageType.CODE_OF_CONDUCT, CodeOfConductPage.class, objectMapper);
  }

  /**
   * Find About Us page in DB and convert to Pojo AboutUs.
   *
   * @return Pojo AboutUs
   */
  public AboutUsPage getAboutUs() {
    final var page = pageRepository.findById(PageType.ABOUT_US.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), AboutUsPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(PageType.ABOUT_US, AboutUsPage.class, objectMapper);
  }

  /**
   * Find Celebrate Her page in DB and convert to Pojo CelebrateHer page.
   *
   * @return Pojo CelebrateHer page
   */
  public CelebrateHerPage getCelebrateHer() {
    final var page = pageRepository.findById(PageType.CELEBRATE_HER.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), CelebrateHerPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(PageType.CELEBRATE_HER, CelebrateHerPage.class, objectMapper);
  }

  /**
   * Find Partners page in DB and convert to Pojo PartnersPage.
   *
   * @return Pojo PartnersPage.
   */
  public PartnersPage getPartners() {
    final var page = pageRepository.findById(PageType.PARTNERS.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), PartnersPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(PageType.PARTNERS, PartnersPage.class, objectMapper);
  }

  /**
   * Find Volunteer page in DB and convert to Pojo VolunteerPage.
   *
   * @return Pojo VolunteerPage.
   */
  public VolunteerPage getVolunteer() {
    final var page = pageRepository.findById(PageType.VOLUNTEER.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), VolunteerPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }

    return pageRepository.getFallback(PageType.VOLUNTEER, VolunteerPage.class, objectMapper);
  }
}
