import { apiFetch } from '@/lib/api';
import {
  CycleStatus,
  MenteeApplicationItem,
  MentorshipCycle,
  MentorshipRecommendationResponse,
  NewCycleRequest,
} from '@/types/mentorship';

const MENTORSHIP_ADMIN_PATH = '/api/platform/v1/admin/mentorship';
const MENTORSHIP_PATH = '/api/platform/v1/mentorship';
const MENTEES_PATH = '/api/platform/v1/mentees';

export async function getMentorshipRecommendations(
  token: string
): Promise<MentorshipRecommendationResponse> {
  return apiFetch<MentorshipRecommendationResponse>(
    `${MENTORSHIP_ADMIN_PATH}/matches/recommendations`,
    { token }
  );
}

/**
 * Fetches the mentorship cycle that is currently open.
 *
 * @param {string} token - Admin bearer token.
 * @return {Promise<MentorshipCycle>} The open cycle; rejects when no cycle is open.
 */
export async function getCurrentCycle(token: string): Promise<MentorshipCycle> {
  return apiFetch<MentorshipCycle>(`${MENTORSHIP_ADMIN_PATH}/cycles/current`, { token });
}

export async function getMenteeApplications(
  cycleId: number,
  statuses: string[],
  token: string,
  mentorId?: number
): Promise<MenteeApplicationItem[]> {
  const params = new URLSearchParams({ status: statuses.join(',') });
  if (mentorId !== undefined) {
    params.append('mentorId', String(mentorId));
  }
  return apiFetch<MenteeApplicationItem[]>(
    `${MENTORSHIP_ADMIN_PATH}/cycles/${cycleId}/applications?${params.toString()}`,
    { token }
  );
}

export async function createManualMatch(
  menteeId: number | string,
  cycleId: number | string,
  mentorId: number | string,
  token: string,
  notes?: string
): Promise<void> {
  return apiFetch<void>(`${MENTEES_PATH}/${menteeId}/cycles/${cycleId}/assign-mentor`, {
    method: 'POST',
    body: { mentorId, notes },
    token,
  });
}

export async function getCycles(year: number, token: string): Promise<MentorshipCycle[]> {
  return apiFetch<MentorshipCycle[]>(`${MENTORSHIP_ADMIN_PATH}/cycles/all?year=${year}`, { token });
}

/**
 * Fetches every cycle that is not draft or cancelled. Unlike {@link getCycles}, any signed-in user
 * can call it.
 */
export async function getPublishedCycles(token: string): Promise<MentorshipCycle[]> {
  return apiFetch<MentorshipCycle[]>(`${MENTORSHIP_PATH}/cycles`, { token });
}

export async function createCycle(
  request: NewCycleRequest,
  token: string
): Promise<MentorshipCycle> {
  return apiFetch<MentorshipCycle>(`${MENTORSHIP_ADMIN_PATH}/cycles`, {
    method: 'POST',
    body: request,
    token,
  });
}

export async function updateCycleStatus(
  cycleId: number,
  status: CycleStatus,
  token: string
): Promise<MentorshipCycle> {
  const params = new URLSearchParams({ cycleId: String(cycleId), status });
  return apiFetch<MentorshipCycle>(`${MENTORSHIP_ADMIN_PATH}/cycles/status?${params.toString()}`, {
    method: 'PATCH',
    token,
  });
}
