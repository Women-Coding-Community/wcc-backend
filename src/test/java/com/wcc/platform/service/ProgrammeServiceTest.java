package com.wcc.platform.service;

import static com.wcc.platform.domain.platform.type.ProgramType.BOOK_CLUB;
import static com.wcc.platform.factories.SetupProgrammeFactories.createProgrammePageTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.repository.PageRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/** Test class for ProgrammeService. */
class ProgrammeServiceTest {
  private ProgrammeService service;

  @Mock private PageRepository pageRepository;
  @Mock private ObjectMapper objectMapper;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);

    objectMapper = new ObjectMapper();
    objectMapper.findAndRegisterModules();

    service = new ProgrammeService(pageRepository, objectMapper);
  }

  @Test
  @SuppressWarnings("unchecked")
  void whenGetTeamGivenRecordExistOnDatabaseThenReturnValidResponse() {
    var programmePage = createProgrammePageTest("init-data/bookClubPage.json");
    var mapPage = objectMapper.convertValue(programmePage, Map.class);
    when(pageRepository.findById(BOOK_CLUB.toPageId())).thenReturn(Optional.of(mapPage));

    var response = service.getProgramme(BOOK_CLUB);

    assertEquals(programmePage.getSection(), response.getSection());
    assertEquals(programmePage.getContact(), response.getContact());
    assertEquals(programmePage.getProgrammeDetails(), response.getProgrammeDetails());
  }

  @Test
  @DisplayName(
      "Given a programme body without id, when creating BOOK_CLUB, "
          + "then it should store the page under page:BOOK_CLUB")
  void shouldStoreCreatedProgrammeUnderRequestedTypeId() {
    Map<String, Object> body = new HashMap<>();
    body.put("section", "book club");

    service.create(BOOK_CLUB, body);

    ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
    verify(pageRepository).create(captor.capture());
    assertThat(captor.getValue().get("id")).isEqualTo(BOOK_CLUB.toPageId());
  }

  @Test
  @SuppressWarnings("unchecked")
  @Disabled(
      "This test is disabled because the equals "
          + "method is different for a record object which is strange.")
  void whenGetTeamGivenRecordExistThenReturnInTheResponse() {
    var programmePage = createProgrammePageTest("init-data/bookClubPage.json");
    var mapPage = objectMapper.convertValue(programmePage, Map.class);

    when(pageRepository.findById(BOOK_CLUB.toPageId())).thenReturn(Optional.of(mapPage));

    var response = service.getProgramme(BOOK_CLUB);

    assertEquals(programmePage, response);
  }
}
