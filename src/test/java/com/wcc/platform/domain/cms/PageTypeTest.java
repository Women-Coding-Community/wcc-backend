package com.wcc.platform.domain.cms;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PageTypeTest {

  @Test
  @DisplayName(
      "Given the events filters page type, when reading its id, then it should be a real page id")
  void shouldUseRealPageIdForEventFilters() {
    assertThat(PageType.EVENT_FILTERS.getId()).isEqualTo("page:EVENT_FILTERS");
  }
}
