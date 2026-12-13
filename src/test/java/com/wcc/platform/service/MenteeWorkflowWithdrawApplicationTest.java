package com.wcc.platform.service;

import static com.wcc.platform.utils.MenteeApplicationTestBuilder.baseBuilder;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.wcc.platform.domain.exceptions.ApplicationMenteeWorkflowException;
import com.wcc.platform.domain.platform.mentorship.ApplicationStatus;
import com.wcc.platform.domain.platform.mentorship.MenteeApplication;
import com.wcc.platform.repository.MenteeApplicationRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MenteeWorkflowWithdrawApplicationTest {

  private static final String WITHDRAW_REASON = "Changed my mind";
  private static final Long APPLICATION_ID = 1L;

  @Mock private MenteeApplicationRepository applicationRepository;

  @InjectMocks private MenteeWorkflowService service;

  @Test
  @DisplayName(
      "Given application is MENTOR_ACCEPTED, when mentee withdraws it before confirmation, "
          + "then it is marked as DROPPED")
  void shouldAllowWithdrawWhenApplicationIsMentorAccepted() {
    final MenteeApplication acceptedApp =
        baseBuilder(APPLICATION_ID, 10L, 30L, 1).status(ApplicationStatus.MENTOR_ACCEPTED).build();
    when(applicationRepository.findById(APPLICATION_ID)).thenReturn(Optional.of(acceptedApp));

    service.withdrawApplication(APPLICATION_ID, WITHDRAW_REASON);

    verify(applicationRepository)
        .updateStatus(APPLICATION_ID, ApplicationStatus.DROPPED, WITHDRAW_REASON);
  }

  @Test
  @DisplayName(
      "Given application is MATCHED, when mentee withdraws it, then it is rejected and "
          + "the status is not changed")
  void shouldRejectWithdrawWhenApplicationIsMatched() {
    final MenteeApplication matchedApp =
        baseBuilder(APPLICATION_ID, 10L, 30L, 1).status(ApplicationStatus.MATCHED).build();
    when(applicationRepository.findById(APPLICATION_ID)).thenReturn(Optional.of(matchedApp));

    assertThatThrownBy(() -> service.withdrawApplication(APPLICATION_ID, WITHDRAW_REASON))
        .isInstanceOf(ApplicationMenteeWorkflowException.class);

    verify(applicationRepository, never())
        .updateStatus(APPLICATION_ID, ApplicationStatus.DROPPED, WITHDRAW_REASON);
  }

  @Test
  @DisplayName(
      "Given application is REJECTED, when mentee withdraws it, then it is rejected and "
          + "the status and response are not changed")
  void shouldRejectWithdrawWhenApplicationIsRejected() {
    final MenteeApplication rejectedApp =
        baseBuilder(APPLICATION_ID, 10L, 30L, 1).status(ApplicationStatus.REJECTED).build();
    when(applicationRepository.findById(APPLICATION_ID)).thenReturn(Optional.of(rejectedApp));

    assertThatThrownBy(() -> service.withdrawApplication(APPLICATION_ID, WITHDRAW_REASON))
        .isInstanceOf(ApplicationMenteeWorkflowException.class);

    verify(applicationRepository, never())
        .updateStatus(APPLICATION_ID, ApplicationStatus.DROPPED, WITHDRAW_REASON);
  }
}
