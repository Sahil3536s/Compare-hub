import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import TrainCard from '../components/trains/TrainCard';
import TrainCardSkeleton from '../components/trains/TrainCardSkeleton';
import TrainDetailsModal from '../components/trains/TrainDetailsModal';
import * as trainService from '../services/trainService';

// Mock trainService
vi.mock('../services/trainService', () => ({
  searchStations: vi.fn(),
  searchTrains: vi.fn(),
  getTrainDetails: vi.fn(),
}));

describe('Smart Train Results & Modal Components (Phase 3D – Step 5)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  // Mock TrainSearchResultDto
  const mockTrain = {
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
    operatingOnDate: true,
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
        quota: 'GN',
      },
      {
        railwayClass: 'SECOND_AC',
        classCode: '2A',
        className: 'AC 2 Tier',
        baseFare: 2980.0,
        cateringIncluded: true,
        availabilityStatus: 'SCHEDULE_ESTIMATE',
        quota: 'GN',
      },
    ],
  };

  // Mock TrainDetailsDto
  const mockDetails = {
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
    stops: [
      {
        stopSequence: 1,
        stationCode: 'NDLS',
        stationName: 'New Delhi',
        arrivalTime: null,
        departureTime: '16:55',
        haltMinutes: 0,
        distanceFromOriginKm: 0,
        dayCount: 1,
      },
      {
        stopSequence: 2,
        stationCode: 'KOTA',
        stationName: 'Kota Junction',
        arrivalTime: '21:30',
        departureTime: '21:40',
        haltMinutes: 10,
        distanceFromOriginKm: 466,
        dayCount: 1,
      },
      {
        stopSequence: 3,
        stationCode: 'MMCT',
        stationName: 'Mumbai Central',
        arrivalTime: '08:35',
        departureTime: null,
        haltMinutes: 0,
        distanceFromOriginKm: 1386,
        dayCount: 2,
      },
    ],
    classesOffered: ['FIRST_AC', 'SECOND_AC', 'THIRD_AC'],
    pantryCarAvailable: true,
    cateringAvailable: true,
    dataSource: {
      sourceType: 'SCHEDULE_BENCHMARK',
      providerName: 'CompareHub Railway Schedule Benchmark Engine',
      retrievedAt: '2026-11-29T17:00:00Z',
      isLiveData: false,
      freshnessInfo: 'Benchmark schedule data loaded from verified Indian Railways timetables',
      disclaimer: 'Schedules and fares are illustrative estimates for planning purposes.',
    },
  };

  // ==========================================
  // TrainCard Tests
  // ==========================================
  describe('TrainCard', () => {
    it('renders train name, number, type, times, and duration', () => {
      render(<TrainCard train={mockTrain} />);

      expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      expect(screen.getByText('#12952')).toBeInTheDocument();
      expect(screen.getByText('Rajdhani Express')).toBeInTheDocument();
      expect(screen.getByText('16:55')).toBeInTheDocument();
      expect(screen.getByText('08:35')).toBeInTheDocument();
      expect(screen.getByText('15h 40m')).toBeInTheDocument();
      expect(screen.getByText('NDLS')).toBeInTheDocument();
      expect(screen.getByText('MMCT')).toBeInTheDocument();
    });

    it('renders class-wise indicative fares and catering icon', () => {
      render(<TrainCard train={mockTrain} />);

      expect(screen.getByText('3A')).toBeInTheDocument();
      expect(screen.getAllByText('₹2,090').length).toBe(2);
      expect(screen.getByText('2A')).toBeInTheDocument();
      expect(screen.getByText('₹2,980')).toBeInTheDocument();
      expect(screen.getByText(/illustrative benchmark estimate/i)).toBeInTheDocument();
    });

    it('renders cheapest and fastest highlight badges when isCheapest and isFastest are true', () => {
      render(<TrainCard train={mockTrain} />);

      expect(screen.getByText(/cheapest fare/i)).toBeInTheDocument();
      expect(screen.getByText(/fastest train/i)).toBeInTheDocument();
    });

    it('invokes onViewDetails callback with trainNumber when action button is clicked', () => {
      const handleViewDetails = vi.fn();
      render(<TrainCard train={mockTrain} onViewDetails={handleViewDetails} />);

      const viewDetailsBtn = screen.getByRole('button', { name: /route & schedule/i });
      fireEvent.click(viewDetailsBtn);

      expect(handleViewDetails).toHaveBeenCalledTimes(1);
      expect(handleViewDetails).toHaveBeenCalledWith('12952');
    });

    it('handles missing optional fields safely without crashing', () => {
      const minimalTrain = {
        trainNumber: '12004',
        trainName: 'Lucknow Shatabdi',
      };
      render(<TrainCard train={minimalTrain} />);

      expect(screen.getByText('Lucknow Shatabdi')).toBeInTheDocument();
      expect(screen.getByText('#12004')).toBeInTheDocument();
    });
  });

  // ==========================================
  // TrainCardSkeleton Tests
  // ==========================================
  describe('TrainCardSkeleton', () => {
    it('renders requested number of pulse skeleton placeholder cards with accessibility attributes', () => {
      render(<TrainCardSkeleton count={2} />);

      const skeleton = screen.getByTestId('train-card-skeleton');
      expect(skeleton).toBeInTheDocument();
      expect(skeleton).toHaveAttribute('role', 'status');
      expect(skeleton).toHaveAttribute('aria-label', 'Loading train search results');
    });
  });

  // ==========================================
  // TrainDetailsModal Tests
  // ==========================================
  describe('TrainDetailsModal', () => {
    it('does not render when isOpen is false', () => {
      render(
        <TrainDetailsModal isOpen={false} trainNumber="12952" onClose={vi.fn()} />
      );

      expect(screen.queryByTestId('train-details-modal')).not.toBeInTheDocument();
    });

    it('fetches train details and renders full route timetable and halts', async () => {
      trainService.getTrainDetails.mockResolvedValueOnce(mockDetails);

      render(
        <TrainDetailsModal isOpen={true} trainNumber="12952" onClose={vi.fn()} />
      );

      // Loading state shown initially
      expect(screen.getByRole('status')).toBeInTheDocument();

      await waitFor(() => {
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });

      // Timetable stops verified
      expect(screen.getByText('Kota Junction')).toBeInTheDocument();
      expect(screen.getByText('KOTA')).toBeInTheDocument();
      expect(screen.getByText('21:30')).toBeInTheDocument();
      expect(screen.getByText('21:40')).toBeInTheDocument();
      expect(screen.getByText('10m')).toBeInTheDocument();
      expect(screen.getByText('466 km')).toBeInTheDocument();

      // Amenities verified
      expect(screen.getByText('Pantry Car Available')).toBeInTheDocument();
      expect(screen.getByText('Onboard Catering')).toBeInTheDocument();

      // Benchmark disclaimer banner verified
      expect(screen.getByRole('region', { name: /train schedule benchmark/i })).toBeInTheDocument();
    });

    it('handles API errors and supports retry callback', async () => {
      trainService.getTrainDetails
        .mockRejectedValueOnce(new Error('Network error loading timetable'))
        .mockResolvedValueOnce(mockDetails);

      render(
        <TrainDetailsModal isOpen={true} trainNumber="12952" onClose={vi.fn()} />
      );

      await waitFor(() => {
        expect(screen.getByText('Unable to load schedule')).toBeInTheDocument();
      });

      const retryBtn = screen.getByRole('button', { name: /try again/i });
      fireEvent.click(retryBtn);

      await waitFor(() => {
        expect(screen.getByText('Tejas Rajdhani Express')).toBeInTheDocument();
      });
    });

    it('calls onClose when close button is clicked or Escape key is pressed', () => {
      const handleClose = vi.fn();
      trainService.getTrainDetails.mockReturnValue(new Promise(() => {})); // pending

      render(
        <TrainDetailsModal isOpen={true} trainNumber="12952" onClose={handleClose} />
      );

      const closeBtn = screen.getByRole('button', { name: /close train details/i });
      fireEvent.click(closeBtn);
      expect(handleClose).toHaveBeenCalledTimes(1);

      // Test Escape key
      fireEvent.keyDown(window, { key: 'Escape' });
      expect(handleClose).toHaveBeenCalledTimes(2);
    });
  });
});
