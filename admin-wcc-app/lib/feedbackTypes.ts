import { Feedback, FeedbackStatus, FeedbackType } from '@/types/feedback';

export type FeedbackTypeOption = {
  value: FeedbackType;
  label: string;
  description: string;
  requiresMentor: boolean;
  requiresCycle: boolean;
  requiresRating: boolean;
};

/** Mirrors the backend FeedbackType enum and the conditional rules of its FeedbackValidator. */
export const FEEDBACK_TYPES: FeedbackTypeOption[] = [
  {
    value: 'MENTOR_REVIEW',
    label: 'Mentor review',
    description: 'Review a mentor you worked with',
    requiresMentor: true,
    requiresCycle: true,
    requiresRating: true,
  },
  {
    value: 'MENTORSHIP_PROGRAM',
    label: 'Mentorship programme',
    description: 'Tell us how a mentorship cycle went',
    requiresMentor: false,
    requiresCycle: true,
    requiresRating: true,
  },
  {
    value: 'COMMUNITY_GENERAL',
    label: 'Community',
    description: 'General feedback about the community',
    requiresMentor: false,
    requiresCycle: false,
    requiresRating: false,
  },
];

export const MENTORSHIP_FEEDBACK_TYPES: FeedbackType[] = ['MENTOR_REVIEW', 'MENTORSHIP_PROGRAM'];
export const COMMUNITY_FEEDBACK_TYPES: FeedbackType[] = ['COMMUNITY_GENERAL'];

export const FEEDBACK_STATUS_META: Record<
  FeedbackStatus,
  { label: string; color: 'warning' | 'success' | 'default' }
> = {
  PENDING: { label: 'Pending', color: 'warning' },
  APPROVED: { label: 'Approved', color: 'success' },
  NOT_PUBLISHED: { label: 'Not Published', color: 'default' },
};

export function feedbackTypeLabel(type: FeedbackType): string {
  return FEEDBACK_TYPES.find((option) => option.value === type)?.label ?? type;
}

export function resolveFeedbackStatus(
  item: Pick<Feedback, 'status' | 'isApproved'>
): FeedbackStatus {
  if (item.status) return item.status;
  return item.isApproved ? 'APPROVED' : 'PENDING';
}
