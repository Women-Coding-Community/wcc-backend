package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupFactories.DEFAULT_CURRENT_PAGE;
import static com.wcc.platform.factories.SetupFactories.DEFAULT_PAGE_SIZE;
import static com.wcc.platform.factories.SetupPagesFactories.createCodeOfConductPageTest;
import static com.wcc.platform.factories.SetupPagesFactories.createCollaboratorPageTest;
import static com.wcc.platform.factories.SetupPagesFactories.createPartnersPageTest;
import static com.wcc.platform.factories.SetupPagesFactories.createTeamPageTest;
import static com.wcc.platform.factories.SetupPagesFactories.createVolunteerPageTest;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.cms.PageType;
import com.wcc.platform.domain.cms.pages.CollaboratorPage;
import com.wcc.platform.domain.cms.pages.TeamPage;
import com.wcc.platform.domain.cms.pages.aboutus.AboutUsPage;
import com.wcc.platform.domain.cms.pages.aboutus.CelebrateHerPage;
import com.wcc.platform.domain.cms.pages.aboutus.CodeOfConductPage;
import com.wcc.platform.domain.cms.pages.aboutus.PartnersPage;
import com.wcc.platform.domain.cms.pages.aboutus.VolunteerPage;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.factories.SetupPagesFactories;
import com.wcc.platform.repository.PageRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@SuppressWarnings("unchecked")
class CmsServiceAboutUsTest {

  @Mock private PageRepository pageRepository;
  @Mock private ObjectMapper objectMapper;
  private CmsAboutUsService service;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    service = new CmsAboutUsService(objectMapper, pageRepository);
  }

  @Test
  void whenGetTeamNotInDatabaseThenReturnFallback() {
    var teamPage = createTeamPageTest();

    when(pageRepository.getFallback(PageType.TEAM, TeamPage.class, objectMapper))
        .thenReturn(teamPage);
    when(pageRepository.findById(PageType.TEAM.getId())).thenReturn(Optional.empty());

    var response = service.getTeam();

    assertEquals(teamPage, response);
  }

  @Test
  void whenGetTeamGivenRecordExistOnDatabaseThenReturnValidResponse() {
    var teamPage = createTeamPageTest();
    var mapPage = new ObjectMapper().convertValue(teamPage, Map.class);

    when(pageRepository.findById(PageType.TEAM.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(TeamPage.class))).thenReturn(teamPage);

    var response = service.getTeam();

    assertEquals(teamPage, response);
  }

  @Test
  void whenGetCollaboratorNotInDatabaseThenReturnFallback() {
    var collaboratorPage = createCollaboratorPageTest();

    when(pageRepository.getFallback(PageType.COLLABORATOR, CollaboratorPage.class, objectMapper))
        .thenReturn(collaboratorPage);
    when(pageRepository.findById(PageType.COLLABORATOR.getId())).thenReturn(Optional.empty());

    var response = service.getCollaborator(DEFAULT_CURRENT_PAGE, DEFAULT_PAGE_SIZE);

    assertEquals(collaboratorPage, response);
  }

  @Test
  void whenGetCollaboratorInDatabase() {
    var collaboratorPage = createCollaboratorPageTest();
    var mapPage = new ObjectMapper().convertValue(collaboratorPage, Map.class);

    when(pageRepository.findById(PageType.COLLABORATOR.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(CollaboratorPage.class)))
        .thenReturn(collaboratorPage);

    var response = service.getCollaborator(DEFAULT_CURRENT_PAGE, DEFAULT_PAGE_SIZE);

    assertEquals(collaboratorPage, response);
  }

  @Test
  @DisplayName(
      "Given a collaborator page with one collaborator, when requesting a page beyond the total, "
          + "then it should throw IllegalArgumentException")
  void shouldThrowIllegalArgumentExceptionWhenCollaboratorPageExceedsTotalPages() {
    var collaboratorPage = createCollaboratorPageTest();
    var mapPage = new ObjectMapper().convertValue(collaboratorPage, Map.class);

    when(pageRepository.findById(PageType.COLLABORATOR.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(CollaboratorPage.class)))
        .thenReturn(collaboratorPage);

    assertThatThrownBy(
            () -> service.getCollaborator(DEFAULT_CURRENT_PAGE + 1, DEFAULT_PAGE_SIZE))
        .isExactlyInstanceOf(IllegalArgumentException.class)
        .hasMessage(
            "currentPage exceeds total pages. Total Pages: 1, Current Page: "
                + (DEFAULT_CURRENT_PAGE + 1));
  }

  @Test
  @DisplayName(
      "Given a stored collaborator page that cannot be converted, when getting collaborators, "
          + "then it should be reported as an internal error")
  void shouldWrapCollaboratorConversionFailureInPlatformInternalException() {
    var mapPage = Map.<String, Object>of("id", PageType.COLLABORATOR.getId());

    when(pageRepository.findById(PageType.COLLABORATOR.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(CollaboratorPage.class)))
        .thenThrow(new IllegalArgumentException("Invalid Json"));

    assertThatThrownBy(() -> service.getCollaborator(DEFAULT_CURRENT_PAGE, DEFAULT_PAGE_SIZE))
        .isExactlyInstanceOf(PlatformInternalException.class)
        .hasMessage("Invalid Json");
  }

  @Test
  void whenGetPartnersNotInDatabaseThenReturnFallback() {
    var partnersPage = createPartnersPageTest();

    when(pageRepository.getFallback(PageType.PARTNERS, PartnersPage.class, objectMapper))
        .thenReturn(partnersPage);
    when(pageRepository.findById(PageType.PARTNERS.getId())).thenReturn(Optional.empty());

    var response = service.getPartners();

    assertEquals(partnersPage, response);
  }

  @Test
  void whenGetPartnersInDatabase() {
    var partnersPage = createPartnersPageTest();
    var mapPage = new ObjectMapper().convertValue(partnersPage, Map.class);

    when(pageRepository.findById(PageType.PARTNERS.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(PartnersPage.class))).thenReturn(partnersPage);

    var response = service.getPartners();

    assertEquals(partnersPage, response);
  }

  @Test
  void whenGetCodeOfConductNotInDatabaseThenReturnFallback() {
    var codeOfConductPage = createCodeOfConductPageTest();

    when(pageRepository.getFallback(
            PageType.CODE_OF_CONDUCT, CodeOfConductPage.class, objectMapper))
        .thenReturn(codeOfConductPage);
    when(pageRepository.findById(PageType.CODE_OF_CONDUCT.getId())).thenReturn(Optional.empty());

    var response = service.getCodeOfConduct();

    assertEquals(codeOfConductPage, response);
  }

  @Test
  void whenGetCodeOfConductInDatabase() {
    var codeOfConductPage = createCodeOfConductPageTest();
    var mapPage = new ObjectMapper().convertValue(codeOfConductPage, Map.class);

    when(pageRepository.findById(PageType.CODE_OF_CONDUCT.getId()))
        .thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(CodeOfConductPage.class)))
        .thenReturn(codeOfConductPage);

    var response = service.getCodeOfConduct();

    assertEquals(codeOfConductPage, response);
  }

  @Test
  void whenGetAboutUsPageNotInDatabaseThenReturnFallback() {
    var aboutUsPage = SetupPagesFactories.createAboutUsPageTest();

    when(pageRepository.getFallback(PageType.ABOUT_US, AboutUsPage.class, objectMapper))
        .thenReturn(aboutUsPage);
    when(pageRepository.findById(PageType.ABOUT_US.getId())).thenReturn(Optional.empty());

    var response = service.getAboutUs();

    assertEquals(aboutUsPage, response);
  }

  @Test
  void whenGetAboutUsPageGivenExistOnDatabaseThenReturnValidResponse() {
    var aboutUsPage = SetupPagesFactories.createAboutUsPageTest();
    var mapPage = new ObjectMapper().convertValue(aboutUsPage, Map.class);

    when(pageRepository.findById(PageType.ABOUT_US.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(AboutUsPage.class))).thenReturn(aboutUsPage);

    var response = service.getAboutUs();

    assertEquals(aboutUsPage, response);
  }

  @Test
  void whenGetCelebrateHerPageNotInDatabaseThenReturnFallback() {
    var celebrateHerPageTest = SetupPagesFactories.createCelebrateHerPageTest();

    when(pageRepository.getFallback(PageType.CELEBRATE_HER, CelebrateHerPage.class, objectMapper))
        .thenReturn(celebrateHerPageTest);
    when(pageRepository.findById(PageType.CELEBRATE_HER.getId())).thenReturn(Optional.empty());

    var response = service.getCelebrateHer();

    assertEquals(celebrateHerPageTest, response);
  }

  @Test
  void whenGetCelebrateHerPageGivenExistOnDatabaseThenReturnValidResponse() {
    var celebrateHerPage = SetupPagesFactories.createCelebrateHerPageTest();
    var mapPage = new ObjectMapper().convertValue(celebrateHerPage, Map.class);

    when(pageRepository.findById(PageType.CELEBRATE_HER.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(CelebrateHerPage.class)))
        .thenReturn(celebrateHerPage);

    var response = service.getCelebrateHer();

    assertEquals(celebrateHerPage, response);
  }

  @Test
  @DisplayName(
      "Given the volunteer page is not in the database, when getting the volunteer page, "
          + "then it should return the volunteerPage.json fallback")
  void shouldReturnVolunteerFallbackWhenNotInDatabase() {
    var volunteerPage = createVolunteerPageTest(PageType.VOLUNTEER.getFileName());

    when(pageRepository.findById(PageType.VOLUNTEER.getId())).thenReturn(Optional.empty());
    when(pageRepository.getFallback(PageType.VOLUNTEER, VolunteerPage.class, objectMapper))
        .thenReturn(volunteerPage);

    var response = service.getVolunteer();

    assertEquals(volunteerPage, response);
  }

  @Test
  @DisplayName(
      "Given the volunteer page is stored in the database, when getting the volunteer page, "
          + "then it should return the converted database content")
  void shouldReturnVolunteerFromDatabaseWhenPresent() {
    var volunteerPage = createVolunteerPageTest(PageType.VOLUNTEER.getFileName());
    var mapPage = new ObjectMapper().convertValue(volunteerPage, Map.class);

    when(pageRepository.findById(PageType.VOLUNTEER.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(VolunteerPage.class))).thenReturn(volunteerPage);

    var response = service.getVolunteer();

    assertEquals(volunteerPage, response);
  }

  @Test
  @DisplayName(
      "Given a stored volunteer page that cannot be converted, when getting the volunteer page, "
          + "then it should be reported as an internal error")
  void shouldWrapVolunteerConversionFailureInPlatformInternalException() {
    var mapPage = Map.<String, Object>of("id", PageType.VOLUNTEER.getId());

    when(pageRepository.findById(PageType.VOLUNTEER.getId())).thenReturn(Optional.of(mapPage));
    when(objectMapper.convertValue(anyMap(), eq(VolunteerPage.class)))
        .thenThrow(new IllegalArgumentException("Invalid Json"));

    assertThatThrownBy(service::getVolunteer)
        .isExactlyInstanceOf(PlatformInternalException.class)
        .hasMessage("Invalid Json");
  }
}
