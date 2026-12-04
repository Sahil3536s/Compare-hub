import React from 'react';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import AlertsPage from '../pages/AlertsPage';
import * as alertService from '../services/alertService';

vi.mock('../services/alertService');
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({
    isAuthenticated: true,
    user: { id: 1, name: 'Sahil', email: 'sahil@example.com' },
  }),
}));

describe('AlertsPage Automated Monitoring & Notification UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('displays no-live-retailer notice, alert statuses, triggered details, history, and consent controls', async () => {
    alertService.getAlertMonitorStatus.mockResolvedValue({
      monitoringEnabled: true,
      cronExpression: '0 */15 * * * *',
      liveRetailerAvailable: false,
      configuredProviders: [],
      blockerMessage: 'Live Indian retailer feeds unavailable: configure AMAZON_CREDENTIAL_ID.',
      emailDeliveryConfigured: false,
    });

    alertService.getPriceAlerts.mockResolvedValue([
      {
        id: 11,
        productId: 101,
        productName: 'Apple iPhone 15 Pro',
        targetPrice: 125000,
        active: true,
        alertStatus: 'TRIGGERED',
        lastCheckedAt: '2026-12-03T12:00:00Z',
        lastCheckedPrice: 122990,
        triggeredPrice: 122990,
        triggeredMerchant: 'Amazon',
        triggeredProductUrl: 'https://www.amazon.in/dp/B0CHX1W1XY',
        notificationStatus: 'SKIPPED_NO_CONSENT',
        notificationError: 'Email alerts consent not granted.',
        emailVerified: true,
        emailAlertsConsent: false,
        history: [
          {
            id: 901,
            eventType: 'TRIGGERED',
            observedPrice: 122990,
            deliveryStatus: 'EVALUATED',
            message: 'Price ₹122990 reached target ₹125000 on Amazon',
            createdAt: '2026-12-03T12:00:00Z',
          },
        ],
      },
    ]);

    alertService.updateAlertNotificationPreferences.mockResolvedValue({
      userId: 1,
      emailVerified: true,
      emailAlertsConsent: true,
    });
    alertService.togglePriceAlertStatus.mockResolvedValue({ id: 11, active: false });

    render(
      <MemoryRouter>
        <AlertsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('No Live Retailer Provider Configured')).toBeInTheDocument();
    });

    expect(screen.getByText('Apple iPhone 15 Pro')).toBeInTheDocument();
    expect(screen.getByText('Triggered')).toBeInTheDocument();
    expect(screen.getByText('Skipped (No Consent)')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /View Offer/i })).toHaveAttribute(
      'href',
      'https://www.amazon.in/dp/B0CHX1W1XY'
    );

    // Toggle history
    fireEvent.click(screen.getByRole('button', { name: /History \(1\)/i }));
    expect(screen.getByText('Alert History')).toBeInTheDocument();
    expect(screen.getByText(/Price ₹122990 reached target ₹125000 on Amazon/i)).toBeInTheDocument();

    // Enable email consent
    fireEvent.click(screen.getByRole('button', { name: /Enable Email Alerts Consent/i }));
    await waitFor(() => {
      expect(alertService.updateAlertNotificationPreferences).toHaveBeenCalledWith({
        emailAlertsConsent: true,
      });
    });

    // Disable alert
    fireEvent.click(screen.getByRole('button', { name: 'Disable' }));
    await waitFor(() => {
      expect(alertService.togglePriceAlertStatus).toHaveBeenCalledWith(11, false);
    });
  });
});
