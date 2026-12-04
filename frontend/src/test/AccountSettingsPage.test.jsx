import React from 'react';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import AccountSettingsPage from '../pages/AccountSettingsPage';
import VerifyEmailPage from '../pages/VerifyEmailPage';
import authService from '../services/authService';
import * as alertService from '../services/alertService';

vi.mock('../services/authService', () => ({
  default: {
    getAccountPreferences: vi.fn(),
    resendVerificationEmail: vi.fn(),
    updateAccountPreferences: vi.fn(),
    unsubscribeAllEmails: vi.fn(),
    verifyEmailToken: vi.fn(),
    unsubscribeWithToken: vi.fn(),
  },
}));

vi.mock('../services/alertService');
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    isAuthenticated: true,
    user: { id: 1, name: 'Sahil', email: 'sahil@example.com' },
  }),
}));

describe('Phase 6 Account Settings and Email Verification UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('shows unverified email controls and blocks opt-in button until verified', async () => {
    alertService.getAlertMonitorStatus.mockResolvedValue({
      emailDeliveryConfigured: false,
    });
    authService.getAccountPreferences.mockResolvedValue({
      userId: 1,
      email: 'sahil@example.com',
      emailVerified: false,
      emailAlertsConsent: false,
      pushAlertsConsent: false,
    });
    authService.resendVerificationEmail.mockResolvedValue({
      tokenIssued: true,
      emailDelivered: false,
      status: 'DELIVERY_UNAVAILABLE',
      message: 'Verification token generated, but SMTP is not configured.',
    });

    render(
      <MemoryRouter>
        <AccountSettingsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Unverified Email')).toBeInTheDocument();
    });

    const emailToggleBtn = screen.getByRole('button', { name: 'Enable Email Notifications' });
    expect(emailToggleBtn).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: 'Resend Verification Email' }));
    await waitFor(() => {
      expect(screen.getByText(/Verification token generated, but SMTP is not configured/i)).toBeInTheDocument();
    });
  });

  it('allows verified users to toggle email/push preferences and unsubscribe cleanly', async () => {
    alertService.getAlertMonitorStatus.mockResolvedValue({
      emailDeliveryConfigured: true,
    });
    authService.getAccountPreferences.mockResolvedValue({
      userId: 1,
      email: 'sahil@example.com',
      emailVerified: true,
      emailAlertsConsent: false,
      pushAlertsConsent: false,
    });
    authService.updateAccountPreferences.mockResolvedValue({
      emailVerified: true,
      emailAlertsConsent: true,
      pushAlertsConsent: true,
    });
    authService.unsubscribeAllEmails.mockResolvedValue({
      emailAlertsConsent: false,
      pushAlertsConsent: false,
      message: 'Unsubscribed from all email price alert notifications.',
    });

    render(
      <MemoryRouter>
        <AccountSettingsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Email Verified')).toBeInTheDocument();
    });

    const emailToggleBtn = screen.getByRole('button', { name: 'Enable Email Notifications' });
    expect(emailToggleBtn).not.toBeDisabled();

    fireEvent.click(emailToggleBtn);
    await waitFor(() => {
      expect(authService.updateAccountPreferences).toHaveBeenCalledWith({ emailAlertsConsent: true });
    });

    fireEvent.click(screen.getByRole('button', { name: 'Unsubscribe from All Emails' }));
    await waitFor(() => {
      expect(authService.unsubscribeAllEmails).toHaveBeenCalled();
      expect(screen.getByText('Unsubscribed from all email price alert notifications.')).toBeInTheDocument();
    });
  });

  it('requires explicit confirmation before verifying email or unsubscribing via link tokens', async () => {
    authService.verifyEmailToken.mockResolvedValue({
      verified: true,
      message: 'Email address verified successfully.',
    });
    authService.unsubscribeWithToken.mockResolvedValue({
      unsubscribed: true,
      message: 'You have been unsubscribed from CompareHub price alert emails.',
    });

    const { unmount } = render(
      <MemoryRouter initialEntries={['/verify-email?token=tok-123']}>
        <Routes>
          <Route path="/verify-email" element={<VerifyEmailPage />} />
        </Routes>
      </MemoryRouter>
    );

    // Must not consume token merely by opening GET route
    expect(authService.verifyEmailToken).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Verify Email Address' }));

    await waitFor(() => {
      expect(authService.verifyEmailToken).toHaveBeenCalledWith('tok-123');
      expect(screen.getByText('Email address verified successfully.')).toBeInTheDocument();
    });
    unmount();

    render(
      <MemoryRouter initialEntries={['/verify-email?unsubscribe=unsub-999']}>
        <Routes>
          <Route path="/verify-email" element={<VerifyEmailPage />} />
        </Routes>
      </MemoryRouter>
    );

    // Must not unsubscribe merely by opening GET unsubscribe URL (email security scanner protection)
    expect(authService.unsubscribeWithToken).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Confirm Unsubscribe' }));

    await waitFor(() => {
      expect(authService.unsubscribeWithToken).toHaveBeenCalledWith('unsub-999');
      expect(screen.getByText('You have been unsubscribed from CompareHub price alert emails.')).toBeInTheDocument();
    });
  });
});
