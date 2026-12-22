import { API_BASE, API_KEY, apiFetch } from '@/lib/api';
import { MentorItem } from '@/types/mentor';

const MENTORS_PATH = '/api/platform/v1/mentors';

type MentorsResponse =
  | MentorItem[]
  | {
      items?: MentorItem[];
      content?: MentorItem[];
      data?: MentorItem[];
    };

function normalize(resp: MentorsResponse): MentorItem[] {
  if (Array.isArray(resp)) return resp;
  if ('items' in resp && Array.isArray(resp.items)) return resp.items;
  if ('content' in resp && Array.isArray(resp.content)) return resp.content;
  if ('data' in resp && Array.isArray(resp.data)) return resp.data;
  return [];
}

export async function getMentors(token: string): Promise<MentorItem[]> {
  const data = await apiFetch<MentorsResponse>(MENTORS_PATH, { token });
  return normalize(data);
}

/**
 * Fetches the active mentors shown on the public mentors page. Unlike {@link getMentors}, any
 * signed-in user can call it.
 */
export async function getActiveMentors(token: string): Promise<MentorItem[]> {
  const page = await apiFetch<{ mentors?: MentorItem[] }>('/api/cms/v1/mentorship/mentors', {
    token,
  });
  return page.mentors ?? [];
}

export async function getMentorById(
  mentorId: string | number,
  token: string
): Promise<MentorItem | null> {
  return apiFetch<MentorItem>(`${MENTORS_PATH}/${mentorId}`, { token });
}

export function formatDriveImageUrl(link?: string | null): string | null {
  if (!link) return null;
  let url: URL;
  try {
    url = new URL(link);
  } catch {
    return link;
  }

  if (url.hostname.toLowerCase() !== 'drive.google.com') return link;

  const pathMatch = url.pathname.match(/\/file\/d\/([a-zA-Z0-9_-]+)/);
  const queryFileId = url.searchParams.get('id');
  const fileId = pathMatch?.[1] ?? queryFileId;
  if (!fileId || !/^[a-zA-Z0-9_-]+$/.test(fileId)) return link;

  return `https://drive.google.com/thumbnail?id=${fileId}&sz=w400`;
}

export async function getMentorProfilePicture(
  mentorId: string | number,
  token: string
): Promise<string | null> {
  try {
    const data = await apiFetch<{ resource?: { driveFileLink?: string } }>(
      `/api/platform/v1/resources/member-profile-picture/${mentorId}`,
      { token }
    );
    const link = data?.resource?.driveFileLink ?? null;
    return formatDriveImageUrl(link);
  } catch {
    return null;
  }
}

export const MAX_PROFILE_PICTURE_SIZE_BYTES = 1 * 1024 * 1024; // 1MB

export async function uploadMentorProfilePicture(
  mentorId: string | number,
  file: File,
  token: string
): Promise<string> {
  if (file.size > MAX_PROFILE_PICTURE_SIZE_BYTES) {
    throw new Error(
      `File size exceeds the maximum allowed limit of ${MAX_PROFILE_PICTURE_SIZE_BYTES / (1024 * 1024)}MB`
    );
  }

  const formData = new FormData();
  formData.append('file', file);

  const headers: Record<string, string> = {
    Authorization: `Bearer ${token}`,
  };
  if (API_KEY) {
    headers['X-API-KEY'] = API_KEY;
  }

  const res = await fetch(
    `${API_BASE}/api/platform/v1/resources/member-profile-picture?memberId=${mentorId}`,
    {
      method: 'POST',
      headers,
      body: formData,
      credentials: 'include',
    }
  );

  if (!res.ok) {
    let message = `${res.status} ${res.statusText || 'Error'}`;
    try {
      const data = await res.json();
      if (data.message) message = data.message;
    } catch {}
    throw new Error(message);
  }

  const data = await res.json();
  const link = data.resource?.driveFileLink ?? '';
  return formatDriveImageUrl(link) || link;
}

export async function approveMentor(mentorId: number | string, token: string): Promise<MentorItem> {
  return apiFetch<MentorItem>(`${MENTORS_PATH}/${mentorId}/accept`, {
    method: 'PATCH',
    token,
  });
}

export async function rejectMentor(
  mentorId: number | string,
  reason: string,
  token: string
): Promise<MentorItem> {
  return apiFetch<MentorItem>(`${MENTORS_PATH}/${mentorId}/reject`, {
    method: 'PATCH',
    body: { reason },
    token,
  });
}
