package com.wcc.platform.service;

import static com.wcc.platform.domain.cms.PageType.EVENT_FILTERS;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wcc.platform.domain.cms.pages.FiltersSection;
import com.wcc.platform.domain.exceptions.PlatformInternalException;
import com.wcc.platform.repository.PageRepository;
import com.wcc.platform.utils.FileUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Page filters related service. */
@Service
public class FilterService {

  private final ObjectMapper objectMapper;
  private final PageRepository pageRepository;

  /**
   * Creates the filter service.
   *
   * @param objectMapper mapper used to convert stored filters into POJOs
   * @param pageRepository repository holding the CMS pages, checked before the bundled file
   */
  @Autowired
  public FilterService(final ObjectMapper objectMapper, final PageRepository pageRepository) {
    this.objectMapper = objectMapper;
    this.pageRepository = pageRepository;
  }

  /**
   * Find the events filters in the database, falling back to the eventFiltersSection.json file.
   *
   * @return {@link FiltersSection}
   */
  public FiltersSection getEventsFilters() {
    final var page = pageRepository.findById(EVENT_FILTERS.getId());
    if (page.isPresent()) {
      try {
        return objectMapper.convertValue(page.get(), FiltersSection.class);
      } catch (IllegalArgumentException exception) {
        throw new PlatformInternalException(exception.getMessage(), exception);
      }
    }
    return readFromFile();
  }

  private FiltersSection readFromFile() {
    try {
      final String filtersData = FileUtil.readFileAsString(EVENT_FILTERS.getFileName());
      return objectMapper.readValue(filtersData, FiltersSection.class);
    } catch (JsonProcessingException exception) {
      throw new PlatformInternalException(exception.getMessage(), exception);
    }
  }
}
