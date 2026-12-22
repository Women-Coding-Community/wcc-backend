import React from 'react';
import { Box, Button, Paper, Stack, Typography } from '@mui/material';

export interface CookieConsentBannerProps {
  onAccept: () => void;
  onReject: () => void;
}

export const CookieConsentBanner: React.FC<CookieConsentBannerProps> = ({ onAccept, onReject }) => {
  return (
    <Paper
      component="aside"
      aria-label="Cookie consent"
      elevation={6}
      sx={{
        position: 'fixed',
        bottom: { xs: 0, sm: 24 },
        right: { xs: 0, sm: 24 },
        left: { xs: 0, sm: 'auto' },
        maxWidth: { xs: '100%', sm: 460 },
        p: 3,
        borderRadius: { xs: 0, sm: 2 },
        border: '1px solid',
        borderColor: 'divider',
        bgcolor: 'background.paper',
        color: 'text.primary',
        zIndex: (theme) => theme.zIndex.snackbar,
      }}
    >
      <Typography variant="body2" sx={{ mb: 2, lineHeight: 1.5 }}>
        We use analytics cookies to understand how the WCC Admin portal is used and improve the
        experience. You can accept or reject analytics cookies below.
      </Typography>
      <Box>
        <Stack direction="row" spacing={1.5} justifyContent="flex-end">
          <Button variant="outlined" color="primary" onClick={onReject} sx={{ minHeight: 36 }}>
            Reject
          </Button>
          <Button variant="contained" color="primary" onClick={onAccept} sx={{ minHeight: 36 }}>
            Accept
          </Button>
        </Stack>
      </Box>
    </Paper>
  );
};
