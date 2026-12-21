import {
  Alert,
  Box,
  Chip,
  CircularProgress,
  Paper,
  Rating,
  Stack,
  Typography,
} from '@mui/material';
import { cycleName } from '@/lib/cycleStatuses';
import {
  FEEDBACK_STATUS_META,
  feedbackTypeLabel,
  resolveFeedbackStatus,
} from '@/lib/feedbackTypes';
import { Feedback } from '@/types/feedback';
import { MentorshipCycle } from '@/types/mentorship';

type FeedbackListSectionProps = {
  title: string;
  subtitle: string;
  emptyMessage: string;
  items: Feedback[];
  cycles: MentorshipCycle[];
  loading: boolean;
  error: string | null;
  mode: 'sent' | 'received';
};

function formatSubject(
  item: Feedback,
  cycles: MentorshipCycle[],
  mode: 'sent' | 'received'
): string {
  const cycle = cycles.find(({ cycleId }) => cycleId === item.mentorshipCycleId);
  const parts =
    mode === 'received'
      ? [cycle && cycleName(cycle), cycle?.mentorshipType]
      : [feedbackTypeLabel(item.feedbackType), item.revieweeName, cycle && cycleName(cycle)];
  return parts.filter(Boolean).join(' · ') || feedbackTypeLabel(item.feedbackType);
}

function getAverageRating(items: Feedback[]): number | null {
  const ratings = items
    .map((item) => item.rating)
    .filter((value): value is number => typeof value === 'number' && value >= 1 && value <= 5);
  if (ratings.length === 0) return null;
  return ratings.reduce((sum, value) => sum + value, 0) / ratings.length;
}

/** Read-only list of feedback sent by a member or received by a mentor. */
export default function FeedbackListSection({
  title,
  subtitle,
  emptyMessage,
  items,
  cycles,
  loading,
  error,
  mode,
}: FeedbackListSectionProps) {
  const averageRating = mode === 'received' ? getAverageRating(items) : null;

  return (
    <Paper sx={{ p: 3, mb: 3 }}>
      <Box
        display="flex"
        alignItems="center"
        justifyContent="space-between"
        flexWrap="wrap"
        gap={1}
      >
        <Box display="flex" alignItems="center" gap={1}>
          <Typography variant="h5">{title}</Typography>
          {!loading && <Chip label={items.length} color="primary" size="small" />}
        </Box>
        {averageRating !== null && (
          <Box display="flex" alignItems="center" gap={0.75}>
            <Rating value={averageRating} precision={0.1} readOnly size="small" />
            <Typography variant="body2" fontWeight={600}>
              {averageRating.toFixed(1)} / 5
            </Typography>
          </Box>
        )}
      </Box>
      <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5, mb: 2 }}>
        {subtitle}
      </Typography>

      {error && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {error}
        </Alert>
      )}

      {loading ? (
        <Box display="flex" justifyContent="center" py={3}>
          <CircularProgress size={28} />
        </Box>
      ) : items.length === 0 ? (
        !error && <Typography color="text.secondary">{emptyMessage}</Typography>
      ) : (
        <Stack spacing={2}>
          {items.map((item) => {
            const status = resolveFeedbackStatus(item);
            const statusMeta = FEEDBACK_STATUS_META[status];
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
                    <Typography fontWeight={600}>{formatSubject(item, cycles, mode)}</Typography>
                    {item.rating && <Rating value={item.rating} readOnly size="small" />}
                  </Box>
                  <Box display="flex" alignItems="center" gap={1}>
                    {mode === 'sent' && item.isAnonymous && (
                      <Chip label="Anonymous" size="small" variant="outlined" />
                    )}
                    <Chip label={statusMeta.label} color={statusMeta.color} size="small" />
                  </Box>
                </Box>
                <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                  {mode === 'received'
                    ? item.isAnonymous || !item.reviewerName
                      ? 'By Anonymous'
                      : `By ${item.reviewerName}`
                    : item.year
                      ? `Year ${item.year}`
                      : ''}
                  {item.createdAt &&
                    `${mode === 'received' || item.year ? ' · ' : ''}${new Date(item.createdAt).toLocaleDateString('en-GB')}`}
                </Typography>
                <Typography sx={{ mt: 1.5, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
                  {item.feedbackText}
                </Typography>
              </Paper>
            );
          })}
        </Stack>
      )}
    </Paper>
  );
}
