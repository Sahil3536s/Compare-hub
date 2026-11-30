import React from 'react';
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import StationAutocomplete from '../components/trains/StationAutocomplete';
import TrainBenchmarkBanner from '../components/trains/TrainBenchmarkBanner';
import * as trainService from '../services/trainService';

// Mock trainService
vi.mock('../services/trainService', () => ({
  searchStations: vi.fn(),
  searchTrains: vi.fn(),
  getTrainDetails: vi.fn(),
}));

describe('Smart Train UI Components (Phase 3D – Step 3)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.useFakeTimers({ shouldAdvanceTime: true });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  // ==========================================
  // StationAutocomplete Component Tests
  // ==========================================
  describe('StationAutocomplete', () => {
    const mockStations = [
      {
        code: 'NDLS',
        name: 'New Delhi',
        cityName: 'Delhi',
        state: 'Delhi',
        zone: 'NR',
        displayName: 'NDLS - New Delhi (Delhi)',
      },
      {
        code: 'NZM',
        name: 'Hazrat Nizamuddin',
        cityName: 'Delhi',
        state: 'Delhi',
        zone: 'NR',
        displayName: 'NZM - Hazrat Nizamuddin (Delhi)',
      },
    ];

    it('renders input with label, placeholder, and ARIA combobox attributes', () => {
      render(
        <StationAutocomplete
          label="Origin Station"
          placeholder="Enter station name or code"
        />
      );

      const input = screen.getByRole('combobox', { name: /origin station/i });
      expect(input).toBeInTheDocument();
      expect(input).toHaveAttribute('placeholder', 'Enter station name or code');
      expect(input).toHaveAttribute('aria-autocomplete', 'list');
      expect(input).toHaveAttribute('aria-expanded', 'false');
    });

    it('debounces user input (~300ms) before calling searchStations', async () => {
      trainService.searchStations.mockResolvedValue(mockStations);

      render(<StationAutocomplete label="Origin Station" />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'del' } });

      // Before timer expires, service should not be called
      expect(trainService.searchStations).not.toHaveBeenCalled();

      // Fast-forward debounce timer (300ms)
      act(() => {
        vi.advanceTimersByTime(300);
      });

      expect(trainService.searchStations).toHaveBeenCalledTimes(1);
      expect(trainService.searchStations).toHaveBeenCalledWith('del', expect.any(AbortSignal));
    });

    it('displays station code, name, and city/state in suggestion dropdown', async () => {
      trainService.searchStations.mockResolvedValue(mockStations);

      render(<StationAutocomplete label="Origin Station" />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'del' } });
      act(() => {
        vi.advanceTimersByTime(300);
      });

      await waitFor(() => {
        expect(screen.getByRole('listbox')).toBeInTheDocument();
      });

      expect(screen.getByText('NDLS')).toBeInTheDocument();
      expect(screen.getByText('New Delhi')).toBeInTheDocument();
      expect(screen.getAllByText('Delhi, Delhi').length).toBe(2);
      expect(screen.getAllByText('NR Zone').length).toBe(2);
    });

    it('invokes onChange with the complete TrainStationDto on selection', async () => {
      trainService.searchStations.mockResolvedValue(mockStations);
      const handleChange = vi.fn();

      render(<StationAutocomplete label="Origin Station" onChange={handleChange} />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'del' } });
      act(() => {
        vi.advanceTimersByTime(300);
      });

      await waitFor(() => {
        expect(screen.getByText('New Delhi')).toBeInTheDocument();
      });

      fireEvent.click(screen.getByText('New Delhi'));

      expect(handleChange).toHaveBeenCalledTimes(1);
      expect(handleChange).toHaveBeenCalledWith(mockStations[0]);
      // Verify input shows formatted station text
      expect(input).toHaveValue('NDLS - New Delhi (Delhi)');
    });

    it('supports keyboard navigation (ArrowDown, ArrowUp, Enter, Escape)', async () => {
      trainService.searchStations.mockResolvedValue(mockStations);
      const handleChange = vi.fn();

      render(<StationAutocomplete label="Origin Station" onChange={handleChange} />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'del' } });
      act(() => {
        vi.advanceTimersByTime(300);
      });

      await waitFor(() => {
        expect(screen.getByRole('listbox')).toBeInTheDocument();
      });

      // Navigate down to first item (NDLS)
      fireEvent.keyDown(input, { key: 'ArrowDown' });
      // Navigate down to second item (NZM)
      fireEvent.keyDown(input, { key: 'ArrowDown' });
      // Navigate up back to first item (NDLS)
      fireEvent.keyDown(input, { key: 'ArrowUp' });

      // Press Enter to select
      fireEvent.keyDown(input, { key: 'Enter' });

      expect(handleChange).toHaveBeenCalledWith(mockStations[0]);

      // Press Escape to dismiss if open
      fireEvent.keyDown(input, { key: 'Escape' });
      expect(screen.queryByRole('listbox')).not.toBeInTheDocument();
    });

    it('displays empty state message when no stations match query', async () => {
      trainService.searchStations.mockResolvedValue([]);

      render(<StationAutocomplete label="Origin Station" />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'xyzunknown' } });
      act(() => {
        vi.advanceTimersByTime(300);
      });

      await waitFor(() => {
        expect(
          screen.getByText(/no matching stations found for/i)
        ).toBeInTheDocument();
      });
    });

    it('handles API errors gracefully without crashing the UI', async () => {
      trainService.searchStations.mockRejectedValue(new Error('Network Error'));

      render(<StationAutocomplete label="Origin Station" />);
      const input = screen.getByRole('combobox');

      fireEvent.change(input, { target: { value: 'del' } });
      act(() => {
        vi.advanceTimersByTime(300);
      });

      await waitFor(() => {
        expect(
          screen.getByText(/station suggestions temporarily unavailable/i)
        ).toBeInTheDocument();
      });
      expect(input).toBeInTheDocument();
    });

    it('clears input and selection when clear button is clicked', () => {
      const handleChange = vi.fn();
      render(
        <StationAutocomplete
          label="Origin Station"
          selectedStation={mockStations[0]}
          onChange={handleChange}
        />
      );

      const clearBtn = screen.getByRole('button', { name: /clear station selection/i });
      fireEvent.click(clearBtn);

      expect(handleChange).toHaveBeenCalledWith(null);
      const input = screen.getByRole('combobox');
      expect(input).toHaveValue('');
    });
  });

  // ==========================================
  // TrainBenchmarkBanner Component Tests
  // ==========================================
  describe('TrainBenchmarkBanner', () => {
    const mockDataSource = {
      sourceType: 'SCHEDULE_BENCHMARK',
      providerName: 'CompareHub Railway Schedule Benchmark Engine',
      retrievedAt: '2026-11-29T17:00:00Z',
      isLiveData: false,
      freshnessInfo: 'Benchmark schedule data loaded from verified Indian Railways timetables',
      disclaimer: 'Schedules and fares are illustrative estimates for planning purposes.',
    };

    it('renders disclaimer text, provider name, and illustrative estimate badge', () => {
      render(<TrainBenchmarkBanner dataSource={mockDataSource} />);

      expect(
        screen.getByText(/Benchmark Schedule & Fare Estimates/i)
      ).toBeInTheDocument();
      expect(screen.getByText('Illustrative Estimate')).toBeInTheDocument();
      expect(
        screen.getByText(/Schedules and fares are illustrative estimates for planning purposes/i)
      ).toBeInTheDocument();
    });

    it('does not display Live IRCTC claim when isLiveData is false', () => {
      render(<TrainBenchmarkBanner dataSource={mockDataSource} />);

      expect(screen.queryByText(/Live IRCTC Sync/i)).not.toBeInTheDocument();
      expect(screen.queryByText(/Live Railway Data/i)).not.toBeInTheDocument();
    });

    it('displays extended metadata when Data Details button is toggled', () => {
      render(<TrainBenchmarkBanner dataSource={mockDataSource} />);

      const detailsBtn = screen.getByRole('button', { name: /data details/i });
      fireEvent.click(detailsBtn);

      expect(screen.getByText('SCHEDULE_BENCHMARK')).toBeInTheDocument();
      expect(
        screen.getByText(/Benchmark schedule data loaded from verified Indian Railways timetables/i)
      ).toBeInTheDocument();
      expect(
        screen.getByText(/Notice regarding booking & seat availability/i)
      ).toBeInTheDocument();
      expect(
        screen.getByText(/SCHEDULE_ESTIMATE/i)
      ).toBeInTheDocument();
    });

    it('handles missing or null dataSource gracefully with resilient defaults', () => {
      render(<TrainBenchmarkBanner dataSource={null} />);

      expect(
        screen.getByRole('region', { name: /train schedule benchmark and transparency notice/i })
      ).toBeInTheDocument();
      expect(screen.getByText(/Illustrative Estimate/i)).toBeInTheDocument();
      expect(
        screen.getByText(/Schedules, intermediate halts, and fares are illustrative benchmark estimates/i)
      ).toBeInTheDocument();
    });
  });
});
