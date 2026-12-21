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
  Tab,
  Tabs,
  TextField,
  Typography,
} from '@mui/material';
import { getErrorMessage } from '@/lib/api';
import { cycleName } from '@/lib/cycleStatuses';
import {
  FEEDBACK_STATUS_META,
  FEEDBACK_TYPES,
  feedbackTypeLabel,
  resolveFeedbackStatus,
} from '@/lib/feedbackTypes';
import {
  approveFeedback,
  deleteFeedback,
  getFeedback,
  unpublishFeedback,
} from '@/services/feedbackService';
import { Feedback, FeedbackStatus, FeedbackType } from '@/types/feedback';
import { MentorshipCycle } from '@/types/mentorship';

const ALL = 'ALL';

const MODERATION_TABS: { status: FeedbackStatus; label: string; emptyMessage: string }[] = [
  {
    status: 'PENDING',
    label: 'Review feedback',
    emptyMessage: 'No feedback waiting for review.',
  },
  {
    status: 'APPROVED',
    label: 'Approved',
    emptyMessage: 'No approved feedback.',
  },
  {
    status: 'NOT_PUBLISHED',
    label: 'Not Published',
    emptyMessage: 'No unpublished feedback.',
  },
];

type FeedbackReviewProps = {
  token: string;
  cycles: MentorshipCycle[];
  title: string;
  subtitle: string;
  allowedTypes: FeedbackType[];
};

function reviewerLabel({ isAnonymous, reviewerName }: Feedback): string {
  if (!reviewerName) return 'Anonymous';
  return isAnonymous ? `${reviewerName} (anonymous)` : reviewerName;
}

/** Lists feedback in Review / Approved / Not Published tabs for a specific moderation domain. */
export default function FeedbackReview({
  token,
  cycles,
  title,
  subtitle,
  allowedTypes,
}: FeedbackReviewProps) {
  const [items, setItems] = useState<Feedback[]>([]);
  const [status, setStatus] = useState<FeedbackStatus>('PENDING');
  const [type, setType] = useState<FeedbackType | typeof ALL>(
    allowedTypes.length === 1 ? allowedTypes[0] : ALL
  );
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [toDelete, setToDelete] = useState<Feedback | null>(null);

  const typeOptions = FEEDBACK_TYPES.filter((option) => allowedTypes.includes(option.value));
  const activeTab = MODERATION_TABS.find((tab) => tab.status === status) ?? MODERATION_TABS[0];

  const fetchItems = useCallback(async () => {
    const requestedType =
      allowedTypes.length === 1 ? allowedTypes[0] : type === ALL ? undefined : type;
    const data = await getFeedback({ status, feedbackType: requestedType }, token);
    return data.filter((item) => allowedTypes.includes(item.feedbackType));
  }, [allowedTypes, status, token, type]);

  useEffect(() => {
    let stale = false;
    setLoading(true);
    setError(null);
    setItems([]);
    fetchItems()
      .then((data) => {
        if (!stale) setItems(data);
      })
      .catch((fetchError: unknown) => {
        if (!stale) setError(getErrorMessage(fetchError, 'Failed to load feedback'));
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
    } catch (actionError: unknown) {
      setError(getErrorMessage(actionError, fallback));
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
    <Paper sx={{ p: 3, mb: 3 }}>
      <Box display="flex" alignItems="center" gap={1}>
        <Typography variant="h5">{title}</Typography>
        {!loading && <Chip label={items.length} color="primary" size="small" />}
      </Box>
      <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, mb: 2 }}>
        {subtitle}
      </Typography>

      <Box
        display="flex"
        alignItems="center"
        justifyContent="space-between"
        flexWrap="wrap"
        gap={2}
        sx={{ borderBottom: 1, borderColor: 'divider', mb: 2 }}
      >
        <Tabs
          value={status}
          onChange={(_event, nextStatus: FeedbackStatus) => setStatus(nextStatus)}
          aria-label={`${title} status tabs`}
        >
          {MODERATION_TABS.map((tab) => (
            <Tab key={tab.status} value={tab.status} label={tab.label} />
          ))}
        </Tabs>

        {typeOptions.length > 1 && (
          <TextField
            select
            size="small"
            label="Type"
            value={type}
            onChange={(e) => setType(e.target.value as FeedbackType | typeof ALL)}
            sx={{ minWidth: 220, mb: 1 }}
          >
            <MenuItem value={ALL}>All</MenuItem>
            {typeOptions.map(({ value, label }) => (
              <MenuItem key={value} value={value}>
                {label}
              </MenuItem>
            ))}
          </TextField>
        )}
      </Box>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box display="flex" justifyContent="center" py={4}>
          <CircularProgress />
        </Box>
      ) : items.length === 0 ? (
        !error && <Typography color="text.secondary">{activeTab.emptyMessage}</Typography>
      ) : (
        <Stack spacing={2}>
          {items.map((item) => {
            const currentStatus = resolveFeedbackStatus(item);
            const statusMeta = FEEDBACK_STATUS_META[currentStatus];
            return (
              <Paper key={item.id} variant="outlined" sx={{ p: 2 }}>
                <Box
                  display="flex"
                  alignItems="center"
                  justifyContent="space-between"
                  flexWrap="wrap"
                  gap={1}
                >
                  <Box display="flex" alignItems="center" gap={1} flexWrap="wrap">
                    <Typography fontWeight={600}>{subject(item)}</Typography>
                    {item.rating && <Rating value={item.rating} readOnly size="small" />}
                  </Box>
                  <Chip label={statusMeta.label} color={statusMeta.color} size="small" />
                </Box>
                <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                  {reviewerLabel(item)}
                  {item.createdAt && ` · ${new Date(item.createdAt).toLocaleDateString('en-GB')}`}
                </Typography>
                <Typography sx={{ my: 1.5, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
                  {item.feedbackText}
                </Typography>
                <Box display="flex" gap={1} flexWrap="wrap">
                  {currentStatus !== 'APPROVED' && (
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
                  {currentStatus !== 'NOT_PUBLISHED' && (
                    <Button
                      size="small"
                      variant="outlined"
                      color="secondary"
                      disabled={submitting}
                      onClick={() =>
                        runAction(
                          item.id,
                          () => unpublishFeedback(item.id, token),
                          'Failed to mark feedback as not published'
                        )
                      }
                    >
                      Not Published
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
            );
          })}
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
