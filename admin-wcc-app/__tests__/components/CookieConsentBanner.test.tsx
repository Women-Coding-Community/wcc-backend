import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { CookieConsentBanner } from '@/components/CookieConsentBanner';

describe('CookieConsentBanner', () => {
  it('renders an accessible cookie consent landmark with Accept and Reject buttons', () => {
    render(<CookieConsentBanner onAccept={jest.fn()} onReject={jest.fn()} />);

    expect(screen.getByRole('complementary', { name: /cookie consent/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Accept' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reject' })).toBeInTheDocument();
  });

  it('calls onAccept when Accept is clicked', () => {
    const onAccept = jest.fn();
    const onReject = jest.fn();

    render(<CookieConsentBanner onAccept={onAccept} onReject={onReject} />);

    fireEvent.click(screen.getByRole('button', { name: 'Accept' }));
    expect(onAccept).toHaveBeenCalledTimes(1);
    expect(onReject).not.toHaveBeenCalled();
  });

  it('calls onReject when Reject is clicked', () => {
    const onAccept = jest.fn();
    const onReject = jest.fn();

    render(<CookieConsentBanner onAccept={onAccept} onReject={onReject} />);

    fireEvent.click(screen.getByRole('button', { name: 'Reject' }));
    expect(onReject).toHaveBeenCalledTimes(1);
    expect(onAccept).not.toHaveBeenCalled();
  });
});
