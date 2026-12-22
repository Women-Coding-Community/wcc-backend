export type FeedbackType = 'MENTOR_REVIEW' | 'COMMUNITY_GENERAL' | 'MENTORSHIP_PROGRAM';

export type FeedbackStatus = 'PENDING' | 'APPROVED' | 'NOT_PUBLISHED';

export type FeedbackRequest = {
  reviewerId: number;
  revieweeId?: number;
  mentorshipCycleId?: number;
  feedbackType: FeedbackType;
  rating?: number;
  feedbackText: string;
  year: number;
  isAnonymous: boolean;
};

export interface Feedback {
  id: number;
  /** Null when the backend hides the reviewer of anonymous feedback. */
  reviewerId?: number | null;
  reviewerName?: string | null;
  revieweeId?: number | null;
  revieweeName?: string | null;
  mentorshipCycleId?: number | null;
  feedbackType: FeedbackType;
  rating?: number | null;
  feedbackText: string;
  year?: number | null;
  isAnonymous: boolean;
  isApproved: boolean;
  status?: FeedbackStatus;
  createdAt?: string;
}
