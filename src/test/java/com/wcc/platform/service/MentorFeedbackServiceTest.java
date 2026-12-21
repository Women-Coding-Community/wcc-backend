package com.wcc.platform.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.cms.pages.mentorship.FeedbackItem;
import com.wcc.platform.domain.cms.pages.mentorship.FeedbackSection;
import com.wcc.platform.domain.platform.feedback.Feedback;
import com.wcc.platform.domain.platform.feedback.FeedbackSearchCriteria;
import com.wcc.platform.domain.platform.mentorship.MentorDto;
import com.wcc.platform.domain.platform.mentorship.MentorshipCycleEntity;
import com.wcc.platform.domain.platform.mentorship.MentorshipType;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import com.wcc.platform.domain.platform.type.MemberType;
import com.wcc.platform.repository.FeedbackRepository;
import com.wcc.platform.repository.MentorshipCycleRepository;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MentorFeedbackServiceTest {

  @Mock private FeedbackRepository feedbackRepository;
  @Mock private MentorshipCycleRepository cycleRepository;

  private MentorFeedbackService service;

  @BeforeEach
  void setUp() {
    service = new MentorFeedbackService(feedbackRepository, cycleRepository);
  }

  @Test
  @DisplayName(
      "Given approved mentor reviews, when loading by mentor, then group, mask anonymous, sort"
          + " newest first, and map cycle type and rating")
  void shouldGroupAndMapApprovedMentorReviews() {
    final var adHocCycle =
        MentorshipCycleEntity.builder()
            .cycleId(10L)
            .mentorshipType(MentorshipType.AD_HOC)
            .build();
    final var longTermCycle =
        MentorshipCycleEntity.builder()
            .cycleId(20L)
            .mentorshipType(MentorshipType.LONG_TERM)
            .build();

    final var olderHistoricalReview =
        Feedback.builder()
            .id(1L)
            .reviewerId(101L)
            .reviewerName("Secret Name")
            .revieweeId(5L)
            .mentorshipCycleId(10L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(4)
            .feedbackText("Helpful guidance in 2024.")
            .year(2024)
            .isAnonymous(true)
            .isApproved(true)
            .createdAt(OffsetDateTime.of(2026, 12, 20, 10, 0, 0, 0, ZoneOffset.UTC))
            .build();

    final var newerLiveReview =
        Feedback.builder()
            .id(2L)
            .reviewerId(102L)
            .reviewerName("Alice Mentee")
            .revieweeId(5L)
            .mentorshipCycleId(20L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(5)
            .feedbackText("Outstanding long-term mentoring!")
            .year(2026)
            .isAnonymous(false)
            .isApproved(true)
            .createdAt(OffsetDateTime.of(2026, 5, 15, 14, 30, 0, 0, ZoneOffset.UTC))
            .build();

    final var unapprovedReview =
        Feedback.builder()
            .id(3L)
            .reviewerId(103L)
            .reviewerName("Bob Pending")
            .revieweeId(5L)
            .mentorshipCycleId(20L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(1)
            .feedbackText("Pending moderation.")
            .year(2026)
            .isAnonymous(false)
            .isApproved(false)
            .status(FeedbackStatus.PENDING)
            .build();

    final var notPublishedReview =
        Feedback.builder()
            .id(5L)
            .reviewerId(105L)
            .reviewerName("Dana Private")
            .revieweeId(5L)
            .mentorshipCycleId(20L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(2)
            .feedbackText("Reviewed and kept not published.")
            .year(2026)
            .isAnonymous(false)
            .isApproved(false)
            .status(FeedbackStatus.NOT_PUBLISHED)
            .build();

    final var communityFeedback =
        Feedback.builder()
            .id(4L)
            .reviewerId(104L)
            .reviewerName("Carol Member")
            .revieweeId(5L)
            .feedbackType(FeedbackType.COMMUNITY_GENERAL)
            .rating(5)
            .feedbackText("Great community!")
            .year(2026)
            .isAnonymous(false)
            .isApproved(true)
            .status(FeedbackStatus.APPROVED)
            .build();

    when(feedbackRepository.getAll(any()))
        .thenReturn(
            List.of(
                olderHistoricalReview,
                newerLiveReview,
                unapprovedReview,
                notPublishedReview,
                communityFeedback));
    when(cycleRepository.getAll()).thenReturn(List.of(adHocCycle, longTermCycle));

    final Map<Long, FeedbackSection> result = service.getApprovedFeedbackByMentor();

    final ArgumentCaptor<FeedbackSearchCriteria> captor =
        ArgumentCaptor.forClass(FeedbackSearchCriteria.class);
    verify(feedbackRepository).getAll(captor.capture());
    assertThat(captor.getValue().getFeedbackType()).isEqualTo(FeedbackType.MENTOR_REVIEW);
    assertThat(captor.getValue().getIsApproved()).isTrue();

    assertThat(result).containsOnlyKeys(5L);
    final FeedbackSection section = result.get(5L);
    assertThat(section.title()).isEqualTo("Reviews");
    assertThat(section.feedbacks()).hasSize(2);

    final FeedbackItem first = section.feedbacks().get(0);
    assertThat(first.name()).isEqualTo("Alice Mentee");
    assertThat(first.feedback()).isEqualTo("Outstanding long-term mentoring!");
    assertThat(first.memberType()).isEqualTo(MemberType.MENTEE);
    assertThat(first.year()).isEqualTo(Year.of(2026));
    assertThat(first.date()).isEqualTo("2026-05-15");
    assertThat(first.rating()).isEqualTo("5");
    assertThat(first.type()).isEqualTo("Long-Term");

    final FeedbackItem second = section.feedbacks().get(1);
    assertThat(second.name()).isEqualTo("Anonymous");
    assertThat(second.feedback()).isEqualTo("Helpful guidance in 2024.");
    assertThat(second.year()).isEqualTo(Year.of(2024));
    assertThat(second.date()).isEqualTo("2024");
    assertThat(second.rating()).isEqualTo("4");
    assertThat(second.type()).isEqualTo("Ad-Hoc");
  }

  @Test
  @DisplayName(
      "Given no approved mentor reviews, when loading by mentor, then return empty map without"
          + " querying cycles")
  void shouldReturnEmptyMapWhenNoApprovedReviewsExist() {
    when(feedbackRepository.getAll(any())).thenReturn(List.of());

    final Map<Long, FeedbackSection> result = service.getApprovedFeedbackByMentor();

    assertThat(result).isEmpty();
    verify(cycleRepository, never()).getAll();
  }

  @Test
  @DisplayName(
      "Given approved review for a mentor, when loading for mentor ID, then return mapped section")
  void shouldReturnFeedbackSectionForSingleMentor() {
    final var review =
        Feedback.builder()
            .id(11L)
            .reviewerId(200L)
            .reviewerName("")
            .revieweeId(7L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(null)
            .feedbackText("Clear explanations and actionable advice.")
            .year(null)
            .isAnonymous(false)
            .isApproved(true)
            .createdAt(OffsetDateTime.of(2026, 6, 1, 9, 0, 0, 0, ZoneOffset.UTC))
            .build();
    when(feedbackRepository.getAll(any())).thenReturn(List.of(review));
    when(cycleRepository.getAll()).thenReturn(List.of());

    final Optional<FeedbackSection> result = service.getApprovedFeedbackForMentor(7L);

    final ArgumentCaptor<FeedbackSearchCriteria> captor =
        ArgumentCaptor.forClass(FeedbackSearchCriteria.class);
    verify(feedbackRepository).getAll(captor.capture());
    assertThat(captor.getValue().getRevieweeId()).isEqualTo(7L);
    assertThat(captor.getValue().getFeedbackType()).isEqualTo(FeedbackType.MENTOR_REVIEW);
    assertThat(captor.getValue().getIsApproved()).isTrue();

    assertThat(result).isPresent();
    final FeedbackItem item = result.get().feedbacks().getFirst();
    assertThat(item.name()).isEqualTo("Anonymous");
    assertThat(item.year()).isEqualTo(Year.of(2026));
    assertThat(item.date()).isEqualTo("2026-06-01");
    assertThat(item.rating()).isNull();
    assertThat(item.type()).isNull();
  }

  @Test
  @DisplayName("Given null mentor ID, when loading for mentor ID, then return empty optional")
  void shouldReturnEmptyWhenMentorIdIsNull() {
    assertThat(service.getApprovedFeedbackForMentor(null)).isEmpty();
    verify(feedbackRepository, never()).getAll(any());
  }

  @Test
  @DisplayName(
      "Given mentor list where only one mentor has approved reviews, when enriching mentors, then"
          + " only that mentor receives a feedbackSection")
  void shouldEnrichOnlyMentorsWithApprovedReviews() {
    final var review =
        Feedback.builder()
            .id(20L)
            .reviewerId(100L)
            .reviewerName("Mentee One")
            .revieweeId(1L)
            .mentorshipCycleId(10L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(5)
            .feedbackText("Awesome mentor!")
            .year(2026)
            .isAnonymous(false)
            .isApproved(true)
            .build();
    final var cycle =
        MentorshipCycleEntity.builder()
            .cycleId(10L)
            .mentorshipType(MentorshipType.AD_HOC)
            .build();
    when(feedbackRepository.getAll(any())).thenReturn(List.of(review));
    when(cycleRepository.getAll()).thenReturn(List.of(cycle));

    final MentorDto mentorWithReview =
        MentorDto.mentorDtoBuilder().id(1L).fullName("Mentor With Review").build();
    final MentorDto mentorWithoutReview =
        MentorDto.mentorDtoBuilder().id(2L).fullName("Mentor Without Review").build();

    final List<MentorDto> enriched =
        service.enrichMentors(List.of(mentorWithReview, mentorWithoutReview));

    assertThat(enriched).hasSize(2);
    assertThat(enriched.get(0).getFeedbackSection()).isNotNull();
    assertThat(enriched.get(0).getFeedbackSection().feedbacks()).hasSize(1);
    assertThat(enriched.get(0).getFeedbackSection().feedbacks().getFirst().rating()).isEqualTo("5");
    assertThat(enriched.get(1).getFeedbackSection()).isNull();
  }

  @Test
  @DisplayName("Given single mentor DTO, when enriching mentor, then feedbackSection is attached")
  void shouldEnrichSingleMentorDto() {
    final var review =
        Feedback.builder()
            .id(21L)
            .reviewerId(100L)
            .reviewerName("Mentee Two")
            .revieweeId(3L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .rating(4)
            .feedbackText("Great coaching!")
            .year(2026)
            .isAnonymous(false)
            .isApproved(true)
            .build();
    when(feedbackRepository.getAll(any())).thenReturn(List.of(review));
    when(cycleRepository.getAll()).thenReturn(List.of());

    final MentorDto mentor = MentorDto.mentorDtoBuilder().id(3L).fullName("Mentor Three").build();

    final MentorDto enriched = service.enrichMentor(mentor);

    assertThat(enriched.getFeedbackSection()).isNotNull();
    assertThat(enriched.getFeedbackSection().feedbacks()).hasSize(1);
    assertThat(enriched.getFeedbackSection().feedbacks().getFirst().name()).isEqualTo("Mentee Two");
    assertThat(enriched.getFeedbackSection().feedbacks().getFirst().rating()).isEqualTo("4");
  }
}
