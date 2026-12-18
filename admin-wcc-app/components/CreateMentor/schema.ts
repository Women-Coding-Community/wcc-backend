import { z } from 'zod';

const countrySchema = z
  .object({
    countryCode: z.string(),
    countryName: z.string(),
  })
  .nullable();

const technicalAreaProficiencySchema = z.object({
  technicalArea: z.string().min(1, 'Technical area is required'),
  proficiencyLevel: z.string().min(1, 'Proficiency level is required'),
});

const languageProficiencySchema = z.object({
  language: z.string().min(1, 'Language is required'),
  proficiencyLevel: z.string().min(1, 'Proficiency level is required'),
});

const linkSchema = z.object({
  title: z.string().optional().default(''),
  uri: z.string(),
});

export const mentorSchema = z.object({
  fullName: z.string().min(1, 'Full name is required'),
  email: z.string().min(1, 'Email is required').email('Invalid email format'),
  position: z.string().min(1, 'Position is required'),
  slackDisplayName: z.string().min(1, 'Slack display name is required'),
  companyName: z.string().optional().default(''),
  city: z.string().optional().default(''),
  country: countrySchema.refine((val) => val !== null, { message: 'Country is required' }),
  memberTypes: z.array(z.string()).min(1, 'At least one member type is required'),
  profileStatus: z.enum(['ACTIVE', 'PENDING']).default('PENDING'),
  bio: z.string().min(1, 'Bio is required'),
  spokenLanguages: z.array(z.string()).default([]),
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
  images: z
    .array(
      z.object({
        path: z.string(),
        alt: z.string(),
        type: z.string(),
      })
    )
    .default([]),
  network: z
    .array(
      z.object({
        type: z.string(),
        link: z.string(),
      })
    )
    .default([]),
  books: z.string().optional().default(''),
  links: z.array(linkSchema).default([]),
});

export type MentorFormData = z.input<typeof mentorSchema>;
