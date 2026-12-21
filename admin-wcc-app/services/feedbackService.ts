import { apiFetch } from '@/lib/api';
import { Feedback, FeedbackRequest, FeedbackType } from '@/types/feedback';

const FEEDBACK_PATH = '/api/platform/v1/feedback';

export async function createFeedback(request: FeedbackRequest, token: string): Promise<Feedback> {
  return apiFetch<Feedback>(FEEDBACK_PATH, { method: 'POST', body: request, token });
}

/**
 * Fetches feedback by approval status. The status is always sent because the backend returns only
 * approved feedback when it is missing.
 */
export async function getFeedback(
  filters: { isApproved: boolean; feedbackType?: FeedbackType },
  token: string
): Promise<Feedback[]> {
  const params = new URLSearchParams({ isApproved: String(filters.isApproved) });
  if (filters.feedbackType) params.append('feedbackType', filters.feedbackType);
  return apiFetch<Feedback[]>(`${FEEDBACK_PATH}?${params.toString()}`, { token });
}

export async function approveFeedback(feedbackId: number, token: string): Promise<void> {
  return apiFetch<void>(`${FEEDBACK_PATH}/${feedbackId}/approve`, { method: 'PATCH', token });
}

export async function deleteFeedback(feedbackId: number, token: string): Promise<void> {
  return apiFetch<void>(`${FEEDBACK_PATH}/${feedbackId}`, { method: 'DELETE', token });
}
