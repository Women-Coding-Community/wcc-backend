package com.wcc.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.wcc.platform.domain.cms.PageType;
import com.wcc.platform.domain.cms.attributes.LabelLink;
import com.wcc.platform.domain.cms.attributes.ListSection;
import com.wcc.platform.domain.cms.pages.FooterSection;
import com.wcc.platform.domain.cms.pages.LandingPage;
import com.wcc.platform.domain.cms.pages.aboutus.PartnersPage;
import com.wcc.platform.domain.exceptions.ContentNotFoundException;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.factories.SetupFactories;
import com.wcc.platform.domain.platform.Partner;
import com.wcc.platform.domain.platform.SocialNetwork;
import com.wcc.platform.domain.platform.SocialNetworkType;
import com.wcc.platform.factories.SetupMentorshipPagesFactories;
import com.wcc.platform.factories.SetupPagesFactories;
import com.wcc.platform.repository.PageRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

class CmsServiceTest {
  private final LandingPage landingPage =
      LandingPage.builder()
          .id(PageType.LANDING_PAGE.getId())
          .heroSection(SetupFactories.createHeroSectionTest())
          .fullBannerSection(SetupFactories.createCommonSectionTest("Page banner section"))
          .feedbackSection(SetupMentorshipPagesFactories.createFeedbackSectionTest())
          .volunteerSection(SetupFactories.createCommonSectionTest("Volunteer"))
          .build();
  @Mock private PageRepository pageRepository;
  @Mock private ObjectMapper objectMapper;
  @Mock private CmsAboutUsService aboutUsService;
  private CmsService service;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);

    service = new CmsService(objectMapper, pageRepository, aboutUsService);
  }

  @Test
  @Disabled("Temporary Disable until migrate to postgres")
  void whenGetLandingPageGivenNotStoredInDatabaseThenThrowsException() {
    var exception = assertThrows(ContentNotFoundException.class, service::getLandingPage);

    assertEquals("Content of Page LANDING_PAGE not found", exception.getMessage());
  }

  @Test
  @SuppressWarnings("unchecked")
  void whenGetLandingPageGivenRecordExistOnDatabaseThenReturnPage() {
    var mapPage =
        new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .convertValue(landingPage, Map.class);

    when(pageRepository.findById(PageType.LANDING_PAGE.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(LandingPage.class))).thenReturn(landingPage);

    var response = service.getLandingPage();

    assertEquals(landingPage, response);
  }

  @Test
  @SuppressWarnings("unchecked")
  void whenGetLandingPageGivenRecordExistOnDatabaseAndHasExceptionToConvertThenThrowsException() {
    var mapPage =
        new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .convertValue(landingPage, Map.class);

    when(pageRepository.findById(PageType.LANDING_PAGE.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(LandingPage.class)))
        .thenThrow(new IllegalArgumentException());

    assertThrows(PlatformInternalException.class, service::getLandingPage);
  }

  @Test
  @DisplayName(
      "Given the footer partners have no items, when getting the footer, "
          + "then it uses the partners page items with the footer title")
  void shouldFillFooterPartnerItemsFromPartnersPage() {
    final PartnersPage partnersPage = SetupPagesFactories.createPartnersPageTest();
    mockFallbackFooter(new ListSection<>("Community Partners", null, null, null));
    when(aboutUsService.getPartners()).thenReturn(partnersPage);

    final FooterSection result = service.getFooter();

    assertThat(result.partners().title()).isEqualTo("Community Partners");
    assertThat(result.partners().items()).isEqualTo(partnersPage.partners().items());
  }

  @Test
  @DisplayName(
      "Given the footer has no partners section, when getting the footer, "
          + "then it uses the partners section of the partners page")
  void shouldUsePartnersPageSectionWhenFooterHasNoPartners() {
    final PartnersPage partnersPage = SetupPagesFactories.createPartnersPageTest();
    mockFallbackFooter(null);
    when(aboutUsService.getPartners()).thenReturn(partnersPage);

    final FooterSection result = service.getFooter();

    assertThat(result.partners()).isEqualTo(partnersPage.partners());
  }

  @Test
  @DisplayName(
      "Given the footer defines its own partner items, when getting the footer, "
          + "then it keeps them and does not read the partners page")
  void shouldKeepFooterPartnerItemsWhenDefined() {
    final ListSection<Partner> footerPartners = SetupFactories.createListSectionPartnerTest();
    mockFallbackFooter(footerPartners);

    final FooterSection result = service.getFooter();

    assertThat(result.partners()).isEqualTo(footerPartners);
    verify(aboutUsService, never()).getPartners();
  }

  @Test
  @DisplayName(
      "Given the partners page has no partners, when getting the footer, "
          + "then the footer is returned unchanged")
  void shouldReturnFooterUnchangedWhenPartnersPageHasNoPartners() {
    final PartnersPage partnersPage = SetupPagesFactories.createPartnersPageTest();
    final FooterSection footer = mockFallbackFooter(null);
    when(aboutUsService.getPartners())
        .thenReturn(
            new PartnersPage(
                partnersPage.id(),
                partnersPage.heroSection(),
                partnersPage.introSection(),
                partnersPage.contact(),
                null));

    final FooterSection result = service.getFooter();

    assertThat(result).isEqualTo(footer);
  }

  @Test
  @DisplayName(
      "Given the partners page is not found, when getting the footer, "
          + "then the footer is returned unchanged")
  void shouldReturnFooterUnchangedWhenPartnersPageIsNotFound() {
    final FooterSection footer = mockFallbackFooter(null);
    when(aboutUsService.getPartners())
        .thenThrow(new ContentNotFoundException(PageType.PARTNERS));

    final FooterSection result = service.getFooter();

    assertThat(result).isEqualTo(footer);
  }

  private FooterSection mockFallbackFooter(final ListSection<Partner> partners) {
    final FooterSection footer =
        new FooterSection(
            PageType.FOOTER.getId(),
            "Follow Us",
            "subtitle",
            "description",
            List.of(new SocialNetwork(SocialNetworkType.SLACK, "slack_link")),
            new LabelLink("title", "label", "uri"),
            partners);
    when(pageRepository.findById(PageType.FOOTER.getId())).thenReturn(Optional.empty());
    when(pageRepository.getFallback(PageType.FOOTER, FooterSection.class, objectMapper))
        .thenReturn(footer);
    return footer;
  }
}
