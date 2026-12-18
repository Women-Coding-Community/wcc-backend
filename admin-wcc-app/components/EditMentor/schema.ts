import { z } from 'zod';

const countrySchema = z
  .object({
    countryCode: z.string(),
    countryName: z.string(),
  })
  .nullable();

const monthAvailabilitySchema = z.object({
  month: z.string(),
  hours: z.number().min(0),
  enabled: z.boolean(),
});

const technicalAreaProficiencySchema = z.object({
  technicalArea: z.string(),
  proficiencyLevel: z.string(),
});

const languageProficiencySchema = z.object({
  language: z.string(),
  proficiencyLevel: z.string(),
});

const linkSchema = z.object({
  title: z.string().optional().default(''),
  uri: z.string(),
});

const baseEditMentorSchema = z.object({
  fullName: z.string().min(1, 'Full name is required'),
  email: z.email('Invalid email format'),
  position: z.string().min(1, 'Position is required'),
  slackDisplayName: z.string().min(1, 'Slack display name is required'),
  companyName: z.string().optional().default(''),
  city: z.string().min(1, 'City is required'),
  country: countrySchema.refine((val) => val !== null, { message: 'Country is required' }),
  spokenLanguages: z.array(z.string()).min(1, 'At least one spoken language is required'),
  bio: z.string().min(1, 'Bio is required'),
  yearsExperience: z
    .union([z.number().min(0), z.literal('')])
    .refine((val) => val !== '', { message: 'Years of experience is required' }),
  technicalAreas: z
    .array(technicalAreaProficiencySchema)
    .min(1, 'At least one technical area is required'),
  programmingLanguages: z
    .array(languageProficiencySchema)
    .min(1, 'At least one programming language is required'),
  mentorshipFocus: z.array(z.string()).min(1, 'At least one mentorship focus area is required'),
  mentorshipType: z.array(z.string()).min(1, 'At least one mentorship type is required'),
  idealMentee: z.string().min(1, 'Ideal mentee description is required'),
  additionalInfo: z.string().optional().default(''),
  calendlyLink: z.string().optional().default(''),
  longTermNumMentee: z.number().min(1, 'Minimum 1 mentee').default(1),
  longTermHours: z.number().min(2, 'Minimum 2 hours').default(2),
  monthAvailability: z.array(monthAvailabilitySchema),
  books: z.string().optional().default(''),
  links: z.array(linkSchema).default([]),
  network: z
    .array(
      z.object({
        type: z.string(),
        link: z.string(),
      })
    )
    .default([]),
});

/**
 * Form validation for the mentor edit form. Long-term commitments must give each
 * mentee at least 2 hours, so `longTermHours / longTermNumMentee` must be >= 2.
 * Only checked when the long-term mentorship type is selected.
 */
export const editMentorSchema = baseEditMentorSchema.superRefine((data, ctx) => {
  if (!data.mentorshipType.includes('LONG_TERM')) return;
  if (data.longTermHours < 2 * data.longTermNumMentee) {
    ctx.addIssue({
      code: 'custom',
      path: ['longTermHours'],
      message: 'Hours must be at least 2 per mentee (e.g. 3 mentees need 6 hours)',
    });
  }
});

export type EditMentorFormData = z.input<typeof editMentorSchema>;
