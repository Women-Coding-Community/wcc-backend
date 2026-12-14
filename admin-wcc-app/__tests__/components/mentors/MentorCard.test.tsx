import '@testing-library/jest-dom';
import { render, screen } from '@testing-library/react';
import MentorCard from '@/components/mentors/MentorCard';
import { MentorItem } from '@/types/mentor';

const DRIVE_VIEW_LINK = 'https://drive.google.com/file/d/file_123/view';
const DRIVE_THUMBNAIL_LINK = 'https://drive.google.com/thumbnail?id=file_123&sz=w400';

const baseMentor: MentorItem = {
  id: 1,
  fullName: 'Ada Lovelace',
};

describe('MentorCard', () => {
  it('Given a mentor with a Drive profile picture, when rendered, then the avatar shows the thumbnail image', () => {
    const mentor: MentorItem = {
      ...baseMentor,
      images: [{ path: DRIVE_VIEW_LINK, alt: 'Profile picture', type: 'DESKTOP' }],
    };

    render(<MentorCard mentor={mentor} />);

    expect(screen.getByRole('img')).toHaveAttribute('src', DRIVE_THUMBNAIL_LINK);
  });

  it('Given a mentor without images, when rendered, then no avatar image is shown', () => {
    render(<MentorCard mentor={baseMentor} />);

    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });
});
