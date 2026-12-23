import { FormEvent, useState } from 'react';

import {
  Alert,
  Autocomplete,
  Box,
  Button,
  Checkbox,
  CircularProgress,
  FormControlLabel,
  FormHelperText,
  ListItemText,
  MenuItem,
  Rating,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { getErrorMessage } from '@/lib/api';
import { trackEvent } from '@/lib/analytics';
import { cycleName } from '@/lib/cycleStatuses';
import { FEEDBACK_TYPES } from '@/lib/feedbackTypes';
import { createFeedback } from '@/services/feedbackService';
import { FeedbackType } from '@/types/feedback';
import { MentorItem } from '@/types/mentor';
import { MentorshipCycle } from '@/types/mentorship';

type FeedbackFormProps = {
  token: string;
  reviewerId: number;
  mentors: MentorItem[];
  cycles: MentorshipCycle[];
  onCreated?: () => void;
};

type FormErrors = Partial<Record<'type' | 'mentor' | 'cycle' | 'rating' | 'text', string>>;

export const MIN_FEEDBACK_LENGTH = 200;

function cycleLabel(cycle?: MentorshipCycle): string {
  return cycle ? `${cycleName(cycle)} · ${cycle.mentorshipType}` : '';
}

/** Form for the signed-in member to send feedback; the fields follow the selected feedback type. */
export default function FeedbackForm({
  token,
  reviewerId,
  mentors,
  cycles,
  onCreated,
}: FeedbackFormProps) {
  const [type, setType] = useState<FeedbackType | ''>('');
  const [mentor, setMentor] = useState<MentorItem | null>(null);
  const [cycleId, setCycleId] = useState('');
  const [rating, setRating] = useState<number | null>(null);
  const [text, setText] = useState('');
  const [isAnonymous, setIsAnonymous] = useState(false);
  const [showErrors, setShowErrors] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState(false);

  const option = FEEDBACK_TYPES.find(({ value }) => value === type);
  const selectedCycle = cycles.find(({ cycleId: id }) => String(id) === cycleId);
  const reviewableMentors = mentors.filter(({ id }) => Number(id) !== reviewerId);
  const trimmedLength = text.trim().length;

  function validate(): FormErrors {
    const found: FormErrors = {};
    if (!option) found.type = 'Select what your feedback is about';
    if (option?.requiresMentor && !mentor) found.mentor = 'Select a mentor';
    if (option?.requiresCycle && !cycleId) found.cycle = 'Select a mentorship cycle';
    if (option?.requiresRating && !rating) found.rating = 'Select a rating';
    if (trimmedLength === 0) {
      found.text = 'Write your feedback';
    } else if (trimmedLength < MIN_FEEDBACK_LENGTH) {
      found.text = `Write at least ${MIN_FEEDBACK_LENGTH} characters (${trimmedLength}/${MIN_FEEDBACK_LENGTH})`;
    }
    return found;
  }

  const errors: FormErrors = showErrors ? validate() : {};

  function resetForm() {
    setType('');
    setMentor(null);
    setCycleId('');
    setRating(null);
    setText('');
    setIsAnonymous(false);
    setShowErrors(false);
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setSubmitted(false);
    setSubmitError(null);

    setShowErrors(true);
    if (!option || Object.keys(validate()).length > 0) return;

    setSubmitting(true);
    try {
      await createFeedback(
        {
          reviewerId,
          revieweeId: option.requiresMentor && mentor ? Number(mentor.id) : undefined,
          mentorshipCycleId: option.requiresCycle ? Number(cycleId) : undefined,
          feedbackType: option.value,
          rating: rating ?? undefined,
          feedbackText: text.trim(),
          year:
            option.requiresCycle && selectedCycle
              ? selectedCycle.cycleYear
              : new Date().getFullYear(),
          isAnonymous,
        },
        token
      );
      resetForm();
      trackEvent('admin_entity_save', { entity: 'feedback', action: 'create', status: 'success' });
      setSubmitted(true);
      onCreated?.();
    } catch (error: unknown) {
      trackEvent('admin_entity_save', { entity: 'feedback', action: 'create', status: 'error' });
      setSubmitError(getErrorMessage(error, 'Failed to send feedback'));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Box component="form" onSubmit={handleSubmit} noValidate sx={{ maxWidth: 640 }}>
      <Stack spacing={2.5}>
        {submitted && (
          <Alert severity="success" onClose={() => setSubmitted(false)}>
            Thank you! Your feedback was sent and is waiting for review.
          </Alert>
        )}
        {submitError && (
          <Alert severity="error" onClose={() => setSubmitError(null)}>
            {submitError}
          </Alert>
        )}

        <TextField
          select
          required
          label="What is your feedback about?"
          value={type}
          onChange={(e) => {
            setType(e.target.value as FeedbackType);
            setShowErrors(false);
          }}
          error={Boolean(errors.type)}
          helperText={errors.type ?? option?.description}
        >
          {FEEDBACK_TYPES.map(({ value, label }) => (
            <MenuItem key={value} value={value}>
              {label}
            </MenuItem>
          ))}
        </TextField>

        {option?.requiresMentor && (
          <Autocomplete
            options={reviewableMentors}
            value={mentor}
            onChange={(_event, value) => setMentor(value)}
            getOptionLabel={({ fullName }) => fullName}
            getOptionKey={({ id }) => id}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            noOptionsText="No mentors found"
            renderInput={(params) => (
              <TextField
                {...params}
                required
                label="Mentor"
                error={Boolean(errors.mentor)}
                helperText={errors.mentor}
              />
            )}
          />
        )}

        {option?.requiresCycle && (
          <TextField
            select
            required
            label="Mentorship cycle"
            value={cycleId}
            onChange={(e) => setCycleId(e.target.value)}
            SelectProps={{
              renderValue: (value) =>
                cycleLabel(cycles.find((cycle) => String(cycle.cycleId) === value)),
            }}
            disabled={cycles.length === 0}
            error={Boolean(errors.cycle)}
            helperText={
              cycles.length === 0 ? 'There are no mentorship cycles to choose from' : errors.cycle
            }
          >
            {cycles.map((cycle) => (
              <MenuItem
                key={cycle.cycleId}
                value={String(cycle.cycleId)}
                sx={{ whiteSpace: 'normal', maxWidth: 640 }}
              >
                <ListItemText primary={cycleLabel(cycle)} secondary={cycle.description?.trim()} />
              </MenuItem>
            ))}
          </TextField>
        )}

        <Box>
          <Typography id="feedback-rating-label" variant="body2" color="text.secondary">
            {option?.requiresRating ? 'Rating *' : 'Rating (optional)'}
          </Typography>
          <Rating
            name="feedback-rating"
            aria-labelledby="feedback-rating-label"
            value={rating}
            onChange={(_event, value) => setRating(value)}
          />
          {errors.rating && <FormHelperText error>{errors.rating}</FormHelperText>}
        </Box>

        <TextField
          required
          multiline
          minRows={4}
          label="Your feedback"
          value={text}
          onChange={(e) => setText(e.target.value)}
          error={Boolean(errors.text)}
          helperText={
            errors.text ??
            (trimmedLength < MIN_FEEDBACK_LENGTH
              ? `${trimmedLength} / ${MIN_FEEDBACK_LENGTH} characters minimum`
              : `${trimmedLength} characters`)
          }
        />

        <Box>
          <FormControlLabel
            control={
              <Checkbox checked={isAnonymous} onChange={(e) => setIsAnonymous(e.target.checked)} />
            }
            label="Publish anonymously"
          />
          <FormHelperText sx={{ mt: 0 }}>
            Your name is not shown with the feedback. It is still stored with your account.
          </FormHelperText>
        </Box>

        <Box>
          <Button type="submit" variant="contained" disabled={submitting}>
            {submitting ? <CircularProgress size={22} /> : 'Send feedback'}
          </Button>
        </Box>
      </Stack>
    </Box>
  );
}
