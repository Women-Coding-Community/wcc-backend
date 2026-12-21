import { useCallback, useEffect, useState } from 'react';

import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  MenuItem,
  Paper,
  Rating,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { getErrorMessage } from '@/lib/api';
import { cycleName } from '@/lib/cycleStatuses';
import { FEEDBACK_TYPES, feedbackTypeLabel } from '@/lib/feedbackTypes';
import { approveFeedback, deleteFeedback, getFeedback } from '@/services/feedbackService';
import { Feedback, FeedbackType } from '@/types/feedback';
import { MentorshipCycle } from '@/types/mentorship';

const ALL = 'ALL';
const PENDING = 'PENDING';
const APPROVED = 'APPROVED';

type FeedbackReviewProps = {
  token: string;
  cycles: MentorshipCycle[];
};

function reviewerLabel({ isAnonymous, reviewerName }: Feedback): string {
  if (!reviewerName) return 'Anonymous';
  return isAnonymous ? `${reviewerName} (anonymous)` : reviewerName;
}

/** Lists pending or approved feedback and lets admins approve or delete it. */
export default function FeedbackReview({ token, cycles }: FeedbackReviewProps) {
  const [items, setItems] = useState<Feedback[]>([]);
  const [status, setStatus] = useState(PENDING);
  const [type, setType] = useState<FeedbackType | typeof ALL>(ALL);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [toDelete, setToDelete] = useState<Feedback | null>(null);

  const fetchItems = useCallback(
    () =>
      getFeedback(
        { isApproved: status === APPROVED, feedbackType: type === ALL ? undefined : type },
        token
      ),
    [status, token, type]
  );

  useEffect(() => {
    let stale = false;
    setLoading(true);
    setError(null);
    setItems([]);
    fetchItems()
      .then((data) => {
        if (!stale) setItems(data);
      })
      .catch((error: unknown) => {
        if (!stale) setError(getErrorMessage(error, 'Failed to load feedback'));
      })
      .finally(() => {
        if (!stale) setLoading(false);
      });
    return () => {
      stale = true;
    };
  }, [fetchItems]);

  async function runAction(id: number, action: () => Promise<void>, fallback: string) {
    setError(null);
    setSubmitting(true);
    try {
      await action();
      setItems((current) => current.filter((item) => item.id !== id));
    } catch (error: unknown) {
      setError(getErrorMessage(error, fallback));
    } finally {
      setSubmitting(false);
      setToDelete(null);
    }
  }

  function subject({ feedbackType, revieweeName, mentorshipCycleId }: Feedback): string {
    const cycle = cycles.find(({ cycleId }) => cycleId === mentorshipCycleId);
    return [feedbackTypeLabel(feedbackType), revieweeName, cycle && cycleName(cycle)]
      .filter(Boolean)
      .join(' · ');
  }

  return (
    <Paper sx={{ p: 3 }}>
      <Box display="flex" alignItems="center" gap={1} mb={2}>
        <Typography variant="h5">Review feedback</Typography>
        {!loading && <Chip label={items.length} color="primary" size="small" />}
      </Box>

      <Box display="flex" gap={2} flexWrap="wrap" mb={2}>
        <TextField
          select
          size="small"
          label="Status"
          value={status}
          onChange={(e) => setStatus(e.target.value)}
          sx={{ minWidth: 180 }}
        >
          <MenuItem value={PENDING}>Pending</MenuItem>
          <MenuItem value={APPROVED}>Approved</MenuItem>
        </TextField>
        <TextField
          select
          size="small"
          label="Type"
          value={type}
          onChange={(e) => setType(e.target.value as FeedbackType | typeof ALL)}
          sx={{ minWidth: 220 }}
        >
          <MenuItem value={ALL}>All</MenuItem>
          {FEEDBACK_TYPES.map(({ value, label }) => (
            <MenuItem key={value} value={value}>
              {label}
            </MenuItem>
          ))}
        </TextField>
      </Box>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box display="flex" justifyContent="center" mt={4}>
          <CircularProgress />
        </Box>
      ) : items.length === 0 ? (
        !error && (
          <Typography color="text.secondary">
            {status === PENDING ? 'No feedback waiting for review.' : 'No approved feedback.'}
          </Typography>
        )
      ) : (
        <Stack spacing={2}>
          {items.map((item) => (
            <Paper key={item.id} variant="outlined" sx={{ p: 2 }}>
              <Box display="flex" alignItems="center" gap={1} flexWrap="wrap">
                <Typography fontWeight={600}>{subject(item)}</Typography>
                {item.rating && <Rating value={item.rating} readOnly size="small" />}
              </Box>
              <Typography variant="body2" color="text.secondary">
                {reviewerLabel(item)}
                {item.createdAt && ` · ${new Date(item.createdAt).toLocaleDateString('en-GB')}`}
              </Typography>
              <Typography sx={{ my: 1.5, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
                {item.feedbackText}
              </Typography>
              <Box display="flex" gap={1}>
                {!item.isApproved && (
                  <Button
                    size="small"
                    variant="contained"
                    color="success"
                    disabled={submitting}
                    onClick={() =>
                      runAction(
                        item.id,
                        () => approveFeedback(item.id, token),
                        'Failed to approve feedback'
                      )
                    }
                  >
                    Approve
                  </Button>
                )}
                <Button
                  size="small"
                  color="error"
                  disabled={submitting}
                  onClick={() => setToDelete(item)}
                >
                  Delete
                </Button>
              </Box>
            </Paper>
          ))}
        </Stack>
      )}

      <Dialog open={toDelete !== null} onClose={() => setToDelete(null)} maxWidth="xs" fullWidth>
        <DialogTitle>Delete feedback?</DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            {toDelete && subject(toDelete)}. This cannot be undone.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setToDelete(null)} disabled={submitting}>
            Cancel
          </Button>
          <Button
            variant="contained"
            color="error"
            disabled={submitting}
            onClick={() =>
              toDelete &&
              runAction(
                toDelete.id,
                () => deleteFeedback(toDelete.id, token),
                'Failed to delete feedback'
              )
            }
          >
            Confirm delete
          </Button>
        </DialogActions>
      </Dialog>
    </Paper>
  );
}
