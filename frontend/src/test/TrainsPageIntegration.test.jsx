import React from 'react';
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import TrainsPage from '../pages/TrainsPage';
import { Navbar } from '../components/Navbar';
import { ROUTES } from '../utils/constants';
import * as trainService from '../services/trainService';
import { AuthProvider } from '../context/AuthContext';

// Mock trainService
vi.mock('../services/trainService', () => ({
  searchStations: vi.fn(),
  searchTrains: vi.fn(),
  getTrainDetails: vi.fn(),
}));

// Mock notificationService for Navbar
vi.mock('../services/notificationService', () => ({
  getNotifications: vi.fn().mockResolvedValue({ notifications: [], unreadCount: 0 }),
  markNotificationAsRead: vi.fn().mockResolvedValue({ success: true }),
  markAllNotificationsAsRead: vi.fn().mockResolvedValue({ success: true }),
}));

describe('Smart Train Page, Routing & Navbar Integration (Phase 3D – Step 6)', () => {
  const mockTrainResult = {
    fromStation: { code: 'NDLS', name: 'New Delhi' },
    toStation: { code: 'MMCT', name: 'Mumbai Central' },
    journeyDate: '2026-12-05',
    totalTrainsFound: 1,
    cheapestPrice: 2090.0,
    cheapestClass: '3A',
    fastestDurationMinutes: 940,
    trains: [
      {
        trainNumber: '12952',
        trainName: 'Tejas Rajdhani Express',
        trainType: 'RAJDHANI',
        originStation: { code: 'NDLS', name: 'New Delhi' },
        destinationStation: { code: 'MMCT', name: 'Mumbai Central' },
        departureTime: '16:55',
        arrivalTime: '08:35',
        durationMinutes: 940,
        formattedDuration: '15h 40m',
        distanceKm: 1386,
        runsOnDays: ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'],
        cheapestFare: 2090.0,
        cheapestClass: '3A',
        isFastest: true,
        isCheapest: true,
        classes: [
          {
            railwayClass: 'THIRD_AC',
            classCode: '3A',
            className: 'AC 3 Tier',
            baseFare: 2090.0,
            cateringIncluded: true,
            availabilityStatus: 'SCHEDULE_ESTIMATE',
          },
        ],
      },
    ],
    dataSource: {
      sourceType: 'SCHEDULE_BENCHMARK',
      providerName: 'CompareHub Railway Schedule Benchmark Engine',
      retrievedAt: '2026-11-29T17:00:00Z',
      isLiveData: false,
      freshnessInfo: 'Standard timetable schedule benchmarks',
      disclaimer: 'Illustrative benchmark estimates for planning.',
    },
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  // ==========================================
  // Navbar Integration Tests
  // ==========================================
  describe('Navbar Integration', () => {
    it('renders "Trains" navigation link beside Flights and Rides', () => {
      render(
        <AuthProvider>
          <MemoryRouter initialEntries={['/']}>
            <Navbar />
          </MemoryRouter>
        </AuthProvider>
      );

      const trainsLinks = screen.getAllByRole('link', { name: /trains/i });
      expect(trainsLinks.length).toBeGreaterThan(0);
      expect(trainsLinks[0]).toHaveAttribute('href', '/trains');

      // Verify Flights and Rides still exist
      const flightsLinks = screen.getAllByRole('link', { name: /flights/i });
      expect(flightsLinks.length).toBeGreaterThan(0);
      expect(flightsLinks[0]).toHaveAttribute('href', '/flights');

      const ridesLinks = screen.getAllByRole('link', { name: /rides/i });
      expect(ridesLinks.length).toBeGreaterThan(0);
      expect(ridesLinks[0]).toHaveAttribute('href', '/rides');
    });

    it('highlights "Trains" link when route is /trains', () => {
      render(
        <AuthProvider>
          <MemoryRouter initialEntries={['/trains']}>
            <Navbar />
          </MemoryRouter>
        </AuthProvider>
      );

      const trainsLink = screen.getAllByRole('link', { name: /trains/i })[0];
      expect(trainsLink.className).toContain('text-indigo-700');
    });
  });

  // ==========================================
  // Route Constants Verification
  // ==========================================
  describe('Route Constants', () => {
    it('defines ROUTES.TRAINS as /trains', () => {
      expect(ROUTES.TRAINS).toBe('/trains');
      expect(ROUTES.FLIGHTS).toBe('/flights');
      expect(ROUTES.RIDES).toBe('/rides');
    });
  });

  // ==========================================
  // TrainsPage Integration Tests
  // ==========================================
  describe('TrainsPage View', () => {
    it('renders IDLE state with hero banner, search form, and popular corridors', () => {
      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      expect(
        screen.getByRole('heading', { name: /Compare Trains, Schedules & Indicative Fares/i })
      ).toBeInTheDocument();
      expect(screen.getByRole('search', { name: /train search form/i })).toBeInTheDocument();
      expect(screen.getByText('Popular Benchmark Corridors')).toBeInTheDocument();
      expect(screen.getByText('Delhi → Mumbai')).toBeInTheDocument();
    });

    it('triggers search when a popular corridor chip is clicked', async () => {
      trainService.searchTrains.mockResolvedValueOnce(mockTrainResult);

      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      const quickRouteBtn = screen.getByText('Delhi → Mumbai');
      fireEvent.click(quickRouteBtn);

      expect(trainService.searchTrains).toHaveBeenCalledTimes(1);
      expect(trainService.searchTrains).toHaveBeenCalledWith(
        expect.objectContaining({
          from: 'NDLS',
          to: 'MMCT',
          sortBy: 'cheapest',
        }),
        expect.any(AbortSignal)
      );

      await waitFor(() => {
        expect(screen.getByText('1 Trains Available')).toBeInTheDocument();
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });
    });

    it('renders EmptyState when search returns no trains', async () => {
      trainService.searchTrains.mockResolvedValueOnce({
        trains: [],
        totalTrainsFound: 0,
      });

      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      const quickRouteBtn = screen.getByText('Delhi → Mumbai');
      fireEvent.click(quickRouteBtn);

      await waitFor(() => {
        expect(screen.getByText('No Trains Found')).toBeInTheDocument();
      });
    });

    it('renders ErrorState with retry action when API request fails', async () => {
      trainService.searchTrains
        .mockRejectedValueOnce(new Error('Backend connection failed'))
        .mockResolvedValueOnce(mockTrainResult);

      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      const quickRouteBtn = screen.getByText('Delhi → Mumbai');
      fireEvent.click(quickRouteBtn);

      await waitFor(() => {
        expect(screen.getByText('Unable to Search Trains')).toBeInTheDocument();
      });

      // Click retry
      const retryBtn = screen.getByRole('button', { name: /try again/i });
      fireEvent.click(retryBtn);

      await waitFor(() => {
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });
    });

    it('re-queries the backend when filter sorting is changed', async () => {
      trainService.searchTrains
        .mockResolvedValueOnce(mockTrainResult)
        .mockResolvedValueOnce(mockTrainResult);

      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      // Start search
      fireEvent.click(screen.getByText('Delhi → Mumbai'));

      await waitFor(() => {
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });

      // Change sorting to fastest
      const fastestSortBtns = screen.getAllByText('Fastest Duration');
      fireEvent.click(fastestSortBtns[0]);

      expect(trainService.searchTrains).toHaveBeenCalledTimes(2);
      expect(trainService.searchTrains).toHaveBeenLastCalledWith(
        expect.objectContaining({
          from: 'NDLS',
          to: 'MMCT',
          sortBy: 'fastest',
        }),
        expect.any(AbortSignal)
      );
    });

    it('opens TrainDetailsModal when View Route & Schedule is clicked', async () => {
      trainService.searchTrains.mockResolvedValueOnce(mockTrainResult);
      trainService.getTrainDetails.mockReturnValue(new Promise(() => {})); // pending

      render(
        <MemoryRouter>
          <TrainsPage />
        </MemoryRouter>
      );

      fireEvent.click(screen.getByText('Delhi → Mumbai'));

      await waitFor(() => {
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });

      const scheduleBtn = screen.getByRole('button', { name: /route & schedule/i });
      fireEvent.click(scheduleBtn);

      expect(screen.getByTestId('train-details-modal')).toBeInTheDocument();
      expect(trainService.getTrainDetails).toHaveBeenCalledWith('12952', expect.any(AbortSignal));
    });
  });
});
