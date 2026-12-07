import { formatDriveImageUrl } from '@/services/mentorService';

describe('formatDriveImageUrl', () => {
  it('Given a Drive file URL, when formatting it, then use the thumbnail endpoint', () => {
    expect(formatDriveImageUrl('https://drive.google.com/file/d/file_123/view')).toBe(
      'https://drive.google.com/thumbnail?id=file_123&sz=w400'
    );
  });

  it('Given an external URL with an id query parameter, when formatting it, then preserve it', () => {
    const externalUrl = 'https://example.com/avatar?id=123';

    expect(formatDriveImageUrl(externalUrl)).toBe(externalUrl);
  });
});
