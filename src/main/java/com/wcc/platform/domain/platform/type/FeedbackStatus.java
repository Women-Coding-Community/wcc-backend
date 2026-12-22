package com.wcc.platform.domain.platform.type;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Moderation lifecycle status of a submitted feedback entry. */
@Getter
@AllArgsConstructor
public enum FeedbackStatus {
  PENDING("Pending"),
  APPROVED("Approved"),
  NOT_PUBLISHED("Not Published");

  private final String description;
}
