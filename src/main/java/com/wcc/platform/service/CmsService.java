package com.wcc.platform.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.cms.PageType;
import com.wcc.platform.domain.cms.attributes.ListSection;
import com.wcc.platform.domain.cms.pages.FooterSection;
import com.wcc.platform.domain.cms.pages.LandingPage;
import com.wcc.platform.domain.cms.pages.events.EventsPage;
import com.wcc.platform.domain.exceptions.ContentNotFoundException;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.domain.platform.Partner;
import com.wcc.platform.repository.PageRepository;
import com.wcc.platform.utils.FileUtil;
import org.springframework.stereotype.Service;

/** CMS service responsible for simple pages. */
@Service
public class CmsService {

  private final ObjectMapper objectMapper;
  private final PageRepository pageRepository;
  private final CmsAboutUsService aboutUsService;

  /**
   * Creates the CMS service.
   *
   * @param objectMapper mapper used to convert stored pages into POJOs
   * @param pageRepository repository holding the CMS pages
   * @param aboutUsService service providing the Partners page, the source of the footer partners
   */
  public CmsService(
      final ObjectMapper objectMapper,
      final PageRepository pageRepository,
      final CmsAboutUsService aboutUsService) {
    this.objectMapper = objectMapper;
    this.pageRepository = pageRepository;
    this.aboutUsService = aboutUsService;
  }

  /**
   * Find the Footer section in DB and convert to Pojo FooterPage.
   *
   * <p>When the footer does not define its own partner items, they are taken from the Partners
   * page, so the partner list is maintained in a single place.
   *
   * @return Footer page
   */
  public FooterSection getFooter() {
    return withPartners(findFooter());
  }

  private FooterSection findFooter() {
    final var page = pageRepository.findById(PageType.FOOTER.getId());

    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), FooterSection.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }
    return pageRepository.getFallback(PageType.FOOTER, FooterSection.class, objectMapper);
  }

  private FooterSection withPartners(final FooterSection footer) {
    final ListSection<Partner> footerPartners = footer.partners();
    if (footerPartners != null
        && footerPartners.items() != null
        && !footerPartners.items().isEmpty()) {
      return footer;
    }

    final ListSection<Partner> pagePartners;
    try {
      pagePartners = aboutUsService.getPartners().partners();
    } catch (ContentNotFoundException e) {
      return footer;
    }
    if (pagePartners == null) {
      return footer;
    }

    final ListSection<Partner> partners =
        footerPartners == null
            ? pagePartners
            : new ListSection<>(
                footerPartners.title(),
                footerPartners.description(),
                footerPartners.link(),
                pagePartners.items());

    return new FooterSection(
        footer.id(),
        footer.title(),
        footer.subtitle(),
        footer.description(),
        footer.network(),
        footer.link(),
        partners);
  }

  /**
   * Find Landing page in DB and convert to Pojo FooterPage.
   *
   * @return Landing page of the community.
   */
  public LandingPage getLandingPage() {
    final var page = pageRepository.findById(PageType.LANDING_PAGE.getId());
    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), LandingPage.class);
      } catch (IllegalArgumentException e) {
        throw new PlatformInternalException(e.getMessage(), e);
      }
    }
    return pageRepository.getFallback(PageType.LANDING_PAGE, LandingPage.class, objectMapper);
  }

  /**
   * Read Json and convert to POJO event page.
   *
   * @return POJO eventsPage
   */
  public EventsPage getEvents() {
    try {
      final var data = FileUtil.readFileAsString(PageType.EVENTS.getFileName());
      return objectMapper.readValue(data, EventsPage.class);
    } catch (JsonProcessingException e) {
      throw new PlatformInternalException(e.getMessage(), e);
    }
  }
}
