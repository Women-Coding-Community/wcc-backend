package com.wcc.platform.service;

import static com.wcc.platform.domain.cms.PageType.EVENT_FILTERS;
import static com.wcc.platform.factories.SetUpFiltersFactories.createFilterSectionTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.cms.pages.FiltersSection;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.repository.PageRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class FiltersServiceTest {

  private ObjectMapper objectMapper;

  private PageRepository pageRepository;

  private FilterService service;

  @BeforeEach
  void setUp() {
    objectMapper = Mockito.mock(ObjectMapper.class);
    pageRepository = Mockito.mock(PageRepository.class);
    service = new FilterService(objectMapper, pageRepository);
  }

  @Test
  @DisplayName(
      "Given event filters are stored, when fetched, then the repository filters are returned")
  void shouldReturnFiltersFromRepositoryWhenPresent() {
    Map<String, Object> row = Map.of("title", "t");
    var expected = new FiltersSection("t", null);
    when(pageRepository.findById(EVENT_FILTERS.getId())).thenReturn(Optional.of(row));
    when(objectMapper.convertValue(row, FiltersSection.class)).thenReturn(expected);

    assertThat(service.getEventsFilters()).isEqualTo(expected);
  }

  @Test
  void givenInvalidJsonForGetFilterThenThrowException() throws JsonProcessingException {
    when(objectMapper.readValue(anyString(), eq(FiltersSection.class)))
        .thenThrow(new JsonProcessingException("Invalid JSON") {});
    var exception = assertThrows(PlatformInternalException.class, service::getEventsFilters);

    assertEquals("Invalid JSON", exception.getMessage());
  }

  @Test
  void givenValidJsonForGetFilterThenReturnSuccessResponse() throws JsonProcessingException {
    when(objectMapper.readValue(anyString(), eq(FiltersSection.class)))
        .thenReturn(createFilterSectionTest());
    var result = service.getEventsFilters();

    assertEquals(createFilterSectionTest(), result);
  }
}
