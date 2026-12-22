import { apiFetch } from '@/lib/api';
import { Feedback, FeedbackRequest, FeedbackStatus, FeedbackType } from '@/types/feedback';

const FEEDBACK_PATH = '/api/platform/v1/feedback';

export async function createFeedback(request: FeedbackRequest, token: string): Promise<Feedback> {
  return apiFetch<Feedback>(FEEDBACK_PATH, { method: 'POST', body: request, token });
}

/**
 * Fetches feedback by moderation status (PENDING, APPROVED, or NOT_PUBLISHED) and optional type.
 */
export async function getFeedback(
  filters: { status: FeedbackStatus; feedbackType?: FeedbackType },
  token: string
): Promise<Feedback[]> {
  const params = new URLSearchParams({ status: filters.status });
  if (filters.feedbackType) params.append('feedbackType', filters.feedbackType);
  return apiFetch<Feedback[]>(`${FEEDBACK_PATH}?${params.toString()}`, { token });
}

/** Fetches all feedback submitted by the currently signed-in member across every status. */
export async function getSentFeedback(token: string): Promise<Feedback[]> {
  return apiFetch<Feedback[]>(`${FEEDBACK_PATH}/sent`, { token });
}

/** Fetches approved mentor reviews received by the currently signed-in mentor. */
export async function getReceivedFeedback(token: string): Promise<Feedback[]> {
  return apiFetch<Feedback[]>(`${FEEDBACK_PATH}/received`, { token });
}

export async function approveFeedback(feedbackId: number, token: string): Promise<void> {
  return apiFetch<void>(`${FEEDBACK_PATH}/${feedbackId}/approve`, { method: 'PATCH', token });
}

export async function unpublishFeedback(feedbackId: number, token: string): Promise<void> {
  return apiFetch<void>(`${FEEDBACK_PATH}/${feedbackId}/unpublish`, { method: 'PATCH', token });
}

export async function deleteFeedback(feedbackId: number, token: string): Promise<void> {
  return apiFetch<void>(`${FEEDBACK_PATH}/${feedbackId}`, { method: 'DELETE', token });
}
