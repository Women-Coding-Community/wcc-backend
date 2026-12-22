package com.wcc.platform.service;

import static com.wcc.platform.factories.SetupFactories.createMemberTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createCommunityGeneralFeedbackDtoTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createCommunityGeneralFeedbackTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createMentorReviewFeedbackDtoTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createMentorReviewFeedbackTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createMentorshipProgramFeedbackDtoTest;
import static com.wcc.platform.factories.SetupFeedbackFactories.createMentorshipProgramFeedbackTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.exceptions.FeedbackNotFoundException;
import com.wcc.platform.domain.exceptions.ForbiddenException;
import com.wcc.platform.domain.exceptions.MemberNotFoundException;
import com.wcc.platform.domain.platform.feedback.Feedback;
import com.wcc.platform.domain.platform.feedback.FeedbackDto;
import com.wcc.platform.domain.platform.feedback.FeedbackSearchCriteria;
import com.wcc.platform.domain.platform.member.Member;
import com.wcc.platform.domain.platform.type.FeedbackStatus;
import com.wcc.platform.domain.platform.type.FeedbackType;
import com.wcc.platform.repository.FeedbackRepository;
import com.wcc.platform.repository.MemberRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@DisplayName("Feedback Service Tests")
@SuppressWarnings("PMD.TooManyMethods")
class FeedbackServiceTest {
  private static final Set<FeedbackType> ALL_TYPES = Set.of(FeedbackType.values());

  @Mock private FeedbackRepository feedbackRepository;
  @Mock private MemberRepository memberRepository;
  private FeedbackService service;
  private Feedback feedback;
  private Feedback communityFeedback;
  private Feedback mentorshipFeedback;
  private FeedbackDto feedbackDto;
  private FeedbackDto communityFeedbackDto;
  private FeedbackDto mentorshipFeedbackDto;
  private Member reviewer;
  private Member reviewee;

  @BeforeEach
  void setUp() {
    MockitoAnnotations.openMocks(this);
    service = new FeedbackService(feedbackRepository, memberRepository);

    feedback = createMentorReviewFeedbackTest();
    communityFeedback = createCommunityGeneralFeedbackTest();
    mentorshipFeedback = createMentorshipProgramFeedbackTest();
    feedback.setIsApproved(true);
    feedbackDto = createMentorReviewFeedbackDtoTest();
    communityFeedbackDto = createCommunityGeneralFeedbackDtoTest();
    mentorshipFeedbackDto = createMentorshipProgramFeedbackDtoTest();
    reviewer = createMemberTest(com.wcc.platform.domain.platform.type.MemberType.MENTOR);
    reviewer.setId(feedbackDto.getReviewerId());
    reviewee = createMemberTest(com.wcc.platform.domain.platform.type.MemberType.MENTEE);
    reviewee.setId(feedbackDto.getRevieweeId());
  }

  @Test
  @DisplayName("Given valid feedback, when creating, then returns created feedback")
  void shouldCreateFeedback() {
    when(memberRepository.findById(feedbackDto.getReviewerId())).thenReturn(Optional.of(reviewer));
    when(memberRepository.findById(feedbackDto.getRevieweeId())).thenReturn(Optional.of(reviewee));
    when(feedbackRepository.create(any(Feedback.class))).thenReturn(feedback);

    final Feedback result = service.createFeedback(feedbackDto);

    assertThat(result).isEqualTo(feedback);
    assertThat(result.getReviewerId()).isEqualTo(feedbackDto.getReviewerId());
    verify(memberRepository).findById(feedbackDto.getReviewerId());
    verify(memberRepository).findById(feedbackDto.getRevieweeId());
    verify(feedbackRepository).create(any(Feedback.class));
  }

  @Test
  @DisplayName(
      "Given community feedback without a reviewee, when creating, then returns feedback without a reviewee")
  void shouldCreateCommunityGeneralFeedbackNoReviewee() {
    when(memberRepository.findById(communityFeedbackDto.getReviewerId()))
        .thenReturn(Optional.of(reviewer));
    when(feedbackRepository.create(any(Feedback.class))).thenReturn(communityFeedback);

    final Feedback result = service.createFeedback(communityFeedbackDto);

    assertThat(result).isEqualTo(communityFeedback);
    assertThat(result.getRevieweeId()).isNull();
    verify(memberRepository).findById(anyLong());
    verify(feedbackRepository).create(any(Feedback.class));
  }

  @Test
  @DisplayName(
      "Given mentorship program feedback, when creating, then returns created feedback")
  void shouldCreateMentorshipProgramFeedbackSuccess() {
    when(memberRepository.findById(mentorshipFeedbackDto.getReviewerId()))
        .thenReturn(Optional.of(reviewer));
    when(feedbackRepository.create(any(Feedback.class))).thenReturn(mentorshipFeedback);

    final Feedback result = service.createFeedback(mentorshipFeedbackDto);

    assertThat(result).isEqualTo(mentorshipFeedback);
    assertThat(result.getMentorshipCycleId()).isNotNull();
    assertThat(result.getRevieweeId()).isNull();
    verify(memberRepository).findById(anyLong());
    verify(feedbackRepository).create(any(Feedback.class));
  }

  @Test
  @DisplayName(
      "Given reviewer does not exist, when creating feedback, then throws MemberNotFoundException")
  void shouldCreateFeedbackReviewerNotFound() {
    when(memberRepository.findById(feedbackDto.getReviewerId())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.createFeedback(feedbackDto))
        .isInstanceOf(MemberNotFoundException.class);
    verify(feedbackRepository, never()).create(any(Feedback.class));
  }

  @Test
  @DisplayName(
      "Given reviewee does not exist, when creating feedback, then throws MemberNotFoundException")
  void shouldCreateFeedbackRevieweeNotFound() {
    when(memberRepository.findById(feedbackDto.getReviewerId())).thenReturn(Optional.of(reviewer));
    when(memberRepository.findById(feedbackDto.getRevieweeId())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.createFeedback(feedbackDto))
        .isInstanceOf(MemberNotFoundException.class);
    verify(feedbackRepository, never()).create(any(Feedback.class));
  }

  @Test
  @DisplayName(
      "Given approved feedback, when updating content, then requires re-approval")
  void shouldUpdateFeedback() {
    final Long feedbackId = 1L;
    feedback.setIsApproved(true);
    feedback.setIsAnonymous(true);
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(feedback));
    when(memberRepository.findById(feedbackDto.getReviewerId())).thenReturn(Optional.of(reviewer));
    when(memberRepository.findById(feedbackDto.getRevieweeId())).thenReturn(Optional.of(reviewee));
    when(feedbackRepository.update(eq(feedbackId), any(Feedback.class))).thenReturn(feedback);

    Feedback result = service.updateFeedback(feedbackId, feedbackDto, ALL_TYPES);

    assertThat(result.getId()).isEqualTo(feedbackId);
    verify(feedbackRepository, times(1)).findById(feedbackId);
    verify(memberRepository).findById(feedbackDto.getReviewerId());
    verify(memberRepository).findById(feedbackDto.getRevieweeId());
    final ArgumentCaptor<Feedback> updatedFeedbackCaptor =
        ArgumentCaptor.forClass(Feedback.class);
    verify(feedbackRepository).update(eq(feedbackId), updatedFeedbackCaptor.capture());
    assertThat(updatedFeedbackCaptor.getValue().getIsApproved()).isFalse();
    assertThat(updatedFeedbackCaptor.getValue().getIsAnonymous()).isFalse();
  }

  @Test
  @DisplayName(
      "Given non-existent feedback ID, when updating, then throws FeedbackNotFoundException")
  void shouldUpdateFeedbackNotFound() {
    final Long feedbackId = 999L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.updateFeedback(feedbackId, feedbackDto, ALL_TYPES))
        .isInstanceOf(FeedbackNotFoundException.class);
    verify(feedbackRepository, never()).update(anyLong(), any(Feedback.class));
  }

  @Test
  @DisplayName("Given existing feedback ID, when retrieving, then returns feedback")
  void shouldGetFeedbackById() {
    final Long feedbackId = 1L;
    feedback.setIsAnonymous(false);
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(feedback));

    final Feedback result = service.getFeedbackById(feedbackId);
    assertThat(result.getId()).isEqualTo(feedbackId);
    assertThat(result).isEqualTo(feedback);
    verify(feedbackRepository).findById(feedbackId);
  }

  @Test
  @DisplayName(
      "Given anonymous feedback, when retrieving by ID, then hides reviewer identity")
  void shouldGetAnonymousFeedbackByIdMasksReviewer() {
    final Long feedbackId = 1L;
    final Feedback anonymousFeedback =
        feedback.toBuilder()
            .reviewerId(42L)
            .reviewerName("Anonymous Reviewer")
            .isAnonymous(true)
            .build();
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(anonymousFeedback));

    final Feedback result = service.getFeedbackById(feedbackId);

    assertThat(result.getReviewerId()).isNull();
    assertThat(result.getReviewerName()).isNull();
    assertThat(anonymousFeedback.getReviewerId()).isEqualTo(42L);
    assertThat(anonymousFeedback.getReviewerName()).isEqualTo("Anonymous Reviewer");
  }

  @Test
  @DisplayName(
      "Given non-existent feedback ID, when retrieving, then throws FeedbackNotFoundException")
  void shouldGetFeedbackByIdNotFound() {
    final Long feedbackId = 999L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getFeedbackById(feedbackId))
        .isInstanceOf(FeedbackNotFoundException.class);
  }

  @Test
  @DisplayName("Given existing feedback ID, when approving, then approves feedback")
  void shouldApproveFeedback() {
    final Long feedbackId = 1L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(feedback));

    service.approveFeedback(feedbackId, ALL_TYPES);

    verify(feedbackRepository, times(1)).findById(feedbackId);
    verify(feedbackRepository).approveFeedback(feedbackId);
  }

  @Test
  @DisplayName(
      "Given non-existent feedback ID, when approving, then throws FeedbackNotFoundException")
  void shouldApproveFeedbackNotFound() {
    final Long feedbackId = 999L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.approveFeedback(feedbackId, ALL_TYPES))
        .isInstanceOf(FeedbackNotFoundException.class);
    verify(feedbackRepository, never()).approveFeedback(anyLong());
  }

  @Test
  @DisplayName(
      "Given existing feedback ID, when changing anonymity, then updates anonymous status")
  void shouldUpdateFeedbackAnonymousStatus() {
    final Long feedbackId = 1L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(feedback));

    service.updateFeedbackAnonymousStatus(feedbackId, true, ALL_TYPES);

    verify(feedbackRepository, times(1)).findById(feedbackId);
    verify(feedbackRepository, times(1)).updateAnonymousStatus(feedbackId, true);
  }

  @Test
  @DisplayName("Given existing feedback ID, when deleting, then deletes feedback")
  void shouldDeleteFeedback() {
    final Long feedbackId = 1L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(feedback));

    service.deleteFeedback(feedbackId, ALL_TYPES);

    verify(feedbackRepository, times(1)).findById(feedbackId);
    verify(feedbackRepository).deleteById(feedbackId);
  }

  @Test
  @DisplayName(
      "Given non-existent feedback ID, when deleting, then throws FeedbackNotFoundException")
  void shouldDeleteFeedbackNotFound() {
    final Long feedbackId = 999L;
    when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.deleteFeedback(feedbackId, ALL_TYPES))
        .isInstanceOf(FeedbackNotFoundException.class);
    verify(feedbackRepository, never()).deleteById(anyLong());
  }

  @Test
  @DisplayName("Given null criteria, when getting all feedback, then returns all feedback")
  void shouldGetAllFeedbackNullCriteria() {
    Feedback feedback1 = createMentorReviewFeedbackTest();
    feedback1.setIsAnonymous(false);
    feedback1.setIsApproved(true);
    Feedback feedback2 = createCommunityGeneralFeedbackTest();
    List<Feedback> expectedList = List.of(feedback1, feedback2);

    when(feedbackRepository.getAll(null)).thenReturn(expectedList);

    List<Feedback> result = service.getAllFeedback(null);

    assertThat(result).isNotNull().hasSize(2).isEqualTo(expectedList);
    verify(feedbackRepository).getAll(null);
  }

  @Test
  @DisplayName("Given empty criteria, when getting all feedback, then returns all feedback")
  void shouldGetAllFeedbackEmptyCriteria() {
    FeedbackSearchCriteria criteria = FeedbackSearchCriteria.builder().build();
    Feedback feedback1 = createMentorReviewFeedbackTest();
    feedback1.setIsApproved(true);
    feedback1.setIsAnonymous(false);
    Feedback feedback2 = createMentorshipProgramFeedbackTest();
    List<Feedback> expectedList = List.of(feedback1, feedback2);

    when(feedbackRepository.getAll(criteria)).thenReturn(expectedList);

    List<Feedback> result = service.getAllFeedback(criteria);

    assertThat(result).isNotNull().hasSize(2).isEqualTo(expectedList);
    verify(feedbackRepository).getAll(criteria);
  }

  @Test
  @DisplayName("Given multiple criteria, when getting all feedback, then returns matching feedback")
  void shouldGetAllFeedbackMultipleCriteria() {
    Long reviewerId = 1L;
    Long revieweeId = 2L;
    Integer year = 2026;
    FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder()
            .reviewerId(reviewerId)
            .revieweeId(revieweeId)
            .year(year)
            .build();

    Feedback feedback1 = createMentorReviewFeedbackTest();
    feedback1.setIsApproved(true);
    feedback1.setIsAnonymous(false);
    Feedback feedback2 = createMentorReviewFeedbackTest();
    feedback2.setId(2L);
    feedback2.setIsApproved(true);
    feedback2.setIsAnonymous(false);
    List<Feedback> expectedList = List.of(feedback1, feedback2);

    when(memberRepository.findById(reviewerId)).thenReturn(Optional.of(reviewer));
    when(memberRepository.findById(revieweeId)).thenReturn(Optional.of(reviewee));
    when(feedbackRepository.getAll(criteria)).thenReturn(expectedList);

    List<Feedback> result = service.getAllFeedback(criteria);

    assertThat(result).isNotNull().hasSize(2).isEqualTo(expectedList);
    verify(memberRepository).findById(reviewerId);
    verify(memberRepository).findById(revieweeId);
    verify(feedbackRepository).getAll(criteria);
  }

  @Test
  @DisplayName(
      "Given anonymous and identified feedback, when getting all feedback, then hides only anonymous reviewer identity")
  void shouldGetAllFeedbackMasksAnonymousReviewer() {
    final FeedbackSearchCriteria criteria = FeedbackSearchCriteria.builder().build();
    final Feedback anonymousFeedback =
        feedback.toBuilder()
            .reviewerId(42L)
            .reviewerName("Anonymous Reviewer")
            .isAnonymous(true)
            .build();
    final Feedback identifiedFeedback =
        communityFeedback.toBuilder()
            .reviewerId(43L)
            .reviewerName("Visible Reviewer")
            .isAnonymous(false)
            .build();
    when(feedbackRepository.getAll(criteria))
        .thenReturn(List.of(anonymousFeedback, identifiedFeedback));

    final List<Feedback> result = service.getAllFeedback(criteria);

    assertThat(result).hasSize(2);
    assertThat(result.get(0).getReviewerId()).isNull();
    assertThat(result.get(0).getReviewerName()).isNull();
    assertThat(result.get(1).getReviewerId()).isEqualTo(43L);
    assertThat(result.get(1).getReviewerName()).isEqualTo("Visible Reviewer");
    assertThat(anonymousFeedback.getReviewerId()).isEqualTo(42L);
    verify(feedbackRepository).getAll(criteria);
  }

  @Test
  @DisplayName(
      "Given reviewer does not exist, when getting all feedback, then throws MemberNotFoundException")
  void shouldGetAllFeedbackReviewerNotFound() {
    Long reviewerId = 999L;
    FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder().reviewerId(reviewerId).build();

    when(memberRepository.findById(reviewerId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getAllFeedback(criteria))
        .isInstanceOf(MemberNotFoundException.class);
    verify(memberRepository).findById(reviewerId);
    verify(feedbackRepository, never()).getAll(any());
  }

  @Test
  @DisplayName(
      "Given reviewee does not exist, when getting all feedback, then throws MemberNotFoundException")
  void shouldGetAllFeedbackRevieweeNotFound() {
    Long reviewerId = 1L;
    Long revieweeId = 999L;
    FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder().reviewerId(reviewerId).revieweeId(revieweeId).build();

    when(memberRepository.findById(reviewerId)).thenReturn(Optional.of(reviewer));
    when(memberRepository.findById(revieweeId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getAllFeedback(criteria))
        .isInstanceOf(MemberNotFoundException.class);
    verify(memberRepository).findById(reviewerId);
    verify(memberRepository).findById(revieweeId);
    verify(feedbackRepository, never()).getAll(any());
  }

  @Test
  @DisplayName("Given feedback exists, when unpublishing, then sets status to NOT_PUBLISHED")
  void shouldUnpublishFeedback() {
    when(feedbackRepository.findById(1L)).thenReturn(Optional.of(feedback));

    service.unpublishFeedback(1L, ALL_TYPES);

    verify(feedbackRepository, times(1)).findById(1L);
    verify(feedbackRepository).updateStatus(1L, FeedbackStatus.NOT_PUBLISHED);
  }

  @Test
  @DisplayName("Given status filter, when getting all feedback, then returns only matching status")
  void shouldFilterByStatus() {
    final Feedback pending = feedback.toBuilder().id(1L).status(FeedbackStatus.PENDING).build();
    final Feedback unpublished =
        feedback.toBuilder().id(2L).status(FeedbackStatus.NOT_PUBLISHED).build();
    final Feedback approved = feedback.toBuilder().id(3L).status(FeedbackStatus.APPROVED).build();
    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder().status(FeedbackStatus.NOT_PUBLISHED).build();
    when(feedbackRepository.getAll(criteria)).thenReturn(List.of(pending, unpublished, approved));

    final List<Feedback> result = service.getAllFeedback(criteria);

    assertThat(result).extracting(Feedback::getId).containsExactly(2L);
  }

  @Test
  @DisplayName(
      "Given member sent feedback in all statuses, when getting sent feedback, then returns all")
  void shouldGetSentFeedbackWithAllStatuses() {
    final Feedback pending = feedback.toBuilder().id(1L).status(FeedbackStatus.PENDING).build();
    final Feedback unpublished =
        feedback.toBuilder().id(2L).status(FeedbackStatus.NOT_PUBLISHED).build();
    final Feedback approved = feedback.toBuilder().id(3L).status(FeedbackStatus.APPROVED).build();
    when(feedbackRepository.getAll(any())).thenReturn(List.of(pending, unpublished, approved));

    final List<Feedback> result = service.getSentFeedback(10L);

    assertThat(result).hasSize(3);
    assertThat(result)
        .extracting(Feedback::getStatus)
        .containsExactlyInAnyOrder(
            FeedbackStatus.PENDING, FeedbackStatus.NOT_PUBLISHED, FeedbackStatus.APPROVED);
  }

  @Test
  @DisplayName(
      "Given mentor has approved and unpublished reviews, when getting received feedback, then"
          + " returns only approved reviews and masks anonymous reviewer")
  void shouldGetReceivedMentorFeedbackOnlyApprovedAndMasked() {
    final Feedback approvedAnon =
        feedback.toBuilder()
            .id(1L)
            .reviewerId(99L)
            .reviewerName("Hidden")
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .status(FeedbackStatus.APPROVED)
            .isApproved(true)
            .isAnonymous(true)
            .build();
    final Feedback unpublished =
        feedback.toBuilder()
            .id(2L)
            .feedbackType(FeedbackType.MENTOR_REVIEW)
            .status(FeedbackStatus.NOT_PUBLISHED)
            .isApproved(false)
            .build();
    when(feedbackRepository.getAll(any())).thenReturn(List.of(approvedAnon, unpublished));

    final List<Feedback> result = service.getReceivedMentorFeedback(20L);

    assertThat(result).hasSize(1);
    assertThat(result.getFirst().getId()).isEqualTo(1L);
    assertThat(result.getFirst().getReviewerName()).isNull();
    assertThat(result.getFirst().getReviewerId()).isNull();
  }

  @Test
  @DisplayName(
      "Given feedback outside moderator scope, when unpublishing, then throws ForbiddenException")
  void shouldThrowForbiddenWhenOutsideModerationScope() {
    when(feedbackRepository.findById(2L)).thenReturn(Optional.of(communityFeedback));
    final Set<FeedbackType> allowedTypes =
        Set.of(FeedbackType.MENTOR_REVIEW, FeedbackType.MENTORSHIP_PROGRAM);

    assertThatThrownBy(() -> service.unpublishFeedback(2L, allowedTypes))
        .isInstanceOf(ForbiddenException.class);
    verify(feedbackRepository, never()).updateStatus(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given target feedbackType outside moderator scope, when updating, then throws Forbidden")
  void shouldThrowForbiddenWhenUpdatingToOutOfScopeType() {
    when(feedbackRepository.findById(2L)).thenReturn(Optional.of(communityFeedback));
    final Set<FeedbackType> allowedTypes = Set.of(FeedbackType.COMMUNITY_GENERAL);

    assertThatThrownBy(() -> service.updateFeedback(2L, feedbackDto, allowedTypes))
        .isInstanceOf(ForbiddenException.class);
    verify(feedbackRepository, never()).update(anyLong(), any());
  }

  @Test
  @DisplayName(
      "Given reviewerId filter, when getting all feedback, then excludes anonymous entries")
  void shouldExcludeAnonymousFeedbackWhenFilteringByReviewerId() {
    final Long reviewerId = 1L;
    final FeedbackSearchCriteria criteria =
        FeedbackSearchCriteria.builder().reviewerId(reviewerId).build();
    final Feedback anonFeedback =
        feedback.toBuilder().id(10L).reviewerId(reviewerId).isAnonymous(true).build();
    final Feedback publicFeedback =
        feedback.toBuilder().id(11L).reviewerId(reviewerId).isAnonymous(false).build();
    when(memberRepository.findById(reviewerId)).thenReturn(Optional.of(reviewer));
    when(feedbackRepository.getAll(criteria)).thenReturn(List.of(anonFeedback, publicFeedback));

    final List<Feedback> result = service.getAllFeedback(criteria);

    assertThat(result).hasSize(1);
    assertThat(result.getFirst().getId()).isEqualTo(11L);
  }
}
