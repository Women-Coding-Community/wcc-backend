import { editMentorSchema } from '@/components/EditMentor/schema';

const validMentor = {
  fullName: 'Ada Lovelace',
  email: 'ada@example.com',
  position: 'Engineer',
  slackDisplayName: 'ada',
  companyName: '',
  city: 'London',
  country: { countryCode: 'GB', countryName: 'United Kingdom' },
  spokenLanguages: ['English'],
  bio: 'Bio',
  yearsExperience: 5,
  technicalAreas: [{ technicalArea: 'Backend', proficiencyLevel: 'Advanced' }],
  programmingLanguages: [{ language: 'Java', proficiencyLevel: 'Advanced' }],
  mentorshipFocus: ['Career'],
  mentorshipType: ['LONG_TERM'],
  idealMentee: 'Someone motivated',
  additionalInfo: '',
  calendlyLink: '',
  longTermNumMentee: 3,
  longTermHours: 4,
  monthAvailability: [],
  books: '',
  links: [],
  network: [],
};

describe('editMentorSchema long-term hours', () => {
  it('Given 3 mentees and 4 hours, when validating, then it should reject the mentor on longTermHours', () => {
    const result = editMentorSchema.safeParse(validMentor);

    expect(result.success).toBe(false);
    expect(result.error?.issues.map((issue) => issue.path.join('.'))).toEqual(['longTermHours']);
  });

  it('Given 2 mentees and 4 hours, when validating, then it should accept the mentor', () => {
    const result = editMentorSchema.safeParse({ ...validMentor, longTermNumMentee: 2 });

    expect(result.success).toBe(true);
  });

  it('Given 0 mentees, when validating, then it should reject the mentor', () => {
    const result = editMentorSchema.safeParse({ ...validMentor, longTermNumMentee: 0 });

    expect(result.success).toBe(false);
  });

  it('Given 0 mentees with 5 hours, when validating, then it should reject the mentor', () => {
    const result = editMentorSchema.safeParse({
      ...validMentor,
      longTermNumMentee: 0,
      longTermHours: 5,
    });

    expect(result.success).toBe(false);
  });

  it('Given 0 hours, when validating, then it should reject the mentor', () => {
    const result = editMentorSchema.safeParse({
      ...validMentor,
      longTermNumMentee: 2,
      longTermHours: 0,
    });

    expect(result.success).toBe(false);
  });
});
