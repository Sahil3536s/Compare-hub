import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import TrainSearchForm from '../components/trains/TrainSearchForm';
import TrainFilterPanel from '../components/trains/TrainFilterPanel';
import * as trainService from '../services/trainService';

// Mock trainService
vi.mock('../services/trainService', () => ({
  searchStations: vi.fn(),
  searchTrains: vi.fn(),
  getTrainDetails: vi.fn(),
}));

describe('Smart Train Search Form & Filter Panel (Phase 3D – Step 4)', () => {
  const ndlsStation = {
    code: 'NDLS',
    name: 'New Delhi',
    cityName: 'Delhi',
    displayName: 'NDLS - New Delhi (Delhi)',
  };

  const mmctStation = {
    code: 'MMCT',
    name: 'Mumbai Central',
    cityName: 'Mumbai',
    displayName: 'MMCT - Mumbai Central (Mumbai)',
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  // ==========================================
  // TrainSearchForm Tests
  // ==========================================
  describe('TrainSearchForm', () => {
    it('renders origin, destination, journey date, travel class, and submit button', () => {
      render(<TrainSearchForm onSearch={vi.fn()} />);

      expect(screen.getByRole('search', { name: /train search form/i })).toBeInTheDocument();
      expect(screen.getByLabelText(/from station/i)).toBeInTheDocument();
      expect(screen.getByLabelText(/to station/i)).toBeInTheDocument();
      expect(screen.getByLabelText(/journey date/i)).toBeInTheDocument();
      expect(screen.getByLabelText(/class:/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /search trains/i })).toBeInTheDocument();
    });

    it('validates against missing stations on submission', () => {
      const handleSearch = vi.fn();
      render(<TrainSearchForm onSearch={handleSearch} />);

      fireEvent.click(screen.getByRole('button', { name: /search trains/i }));

      expect(handleSearch).not.toHaveBeenCalled();
      expect(screen.getByText(/please select a valid origin station/i)).toBeInTheDocument();
    });

    it('validates and rejects identical origin and destination stations', () => {
      const handleSearch = vi.fn();
      render(
        <TrainSearchForm
          onSearch={handleSearch}
          initialValues={{
            fromStation: ndlsStation,
            toStation: ndlsStation,
          }}
        />
      );

      fireEvent.click(screen.getByRole('button', { name: /search trains/i }));

      expect(handleSearch).not.toHaveBeenCalled();
      expect(
        screen.getByText(/origin and destination stations cannot be identical/i)
      ).toBeInTheDocument();
    });

    it('swaps origin and destination stations when swap button is clicked', () => {
      render(
        <TrainSearchForm
          onSearch={vi.fn()}
          initialValues={{
            fromStation: ndlsStation,
            toStation: mmctStation,
          }}
        />
      );

      const fromInput = screen.getByLabelText(/from station/i);
      const toInput = screen.getByLabelText(/to station/i);

      expect(fromInput).toHaveValue('NDLS - New Delhi (Delhi)');
      expect(toInput).toHaveValue('MMCT - Mumbai Central (Mumbai)');

      const swapBtn = screen.getByRole('button', { name: /swap origin and destination stations/i });
      fireEvent.click(swapBtn);

      expect(fromInput).toHaveValue('MMCT - Mumbai Central (Mumbai)');
      expect(toInput).toHaveValue('NDLS - New Delhi (Delhi)');
    });

    it('validates against past journey dates', () => {
      const handleSearch = vi.fn();
      render(
        <TrainSearchForm
          onSearch={handleSearch}
          initialValues={{
            fromStation: ndlsStation,
            toStation: mmctStation,
            date: '2020-01-01',
          }}
        />
      );

      fireEvent.click(screen.getByRole('button', { name: /search trains/i }));

      expect(handleSearch).not.toHaveBeenCalled();
      expect(screen.getByText(/journey date cannot be in the past/i)).toBeInTheDocument();
    });

    it('submits correctly with uppercase station codes, date, and selected class', () => {
      const handleSearch = vi.fn();
      render(
        <TrainSearchForm
          onSearch={handleSearch}
          initialValues={{
            fromStation: ndlsStation,
            toStation: mmctStation,
            date: '2026-12-05',
            travelClass: '3A',
          }}
        />
      );

      fireEvent.click(screen.getByRole('button', { name: /search trains/i }));

      expect(handleSearch).toHaveBeenCalledTimes(1);
      expect(handleSearch).toHaveBeenCalledWith({
        from: 'NDLS',
        to: 'MMCT',
        date: '2026-12-05',
        travelClass: '3A',
        fromStation: ndlsStation,
        toStation: mmctStation,
      });
    });

    it('omits travelClass when "all" is selected on submission', () => {
      const handleSearch = vi.fn();
      render(
        <TrainSearchForm
          onSearch={handleSearch}
          initialValues={{
            fromStation: ndlsStation,
            toStation: mmctStation,
            date: '2026-12-05',
            travelClass: 'all',
          }}
        />
      );

      fireEvent.click(screen.getByRole('button', { name: /search trains/i }));

      expect(handleSearch).toHaveBeenCalledWith({
        from: 'NDLS',
        to: 'MMCT',
        date: '2026-12-05',
        travelClass: undefined,
        fromStation: ndlsStation,
        toStation: mmctStation,
      });
    });
  });

  // ==========================================
  // TrainFilterPanel Tests
  // ==========================================
  describe('TrainFilterPanel', () => {
    it('renders sorting options matching backend TrainSearchServiceImpl', () => {
      render(<TrainFilterPanel sortBy="cheapest" onChange={vi.fn()} />);

      expect(screen.getByText('Cheapest Fare')).toBeInTheDocument();
      expect(screen.getByText('Fastest Duration')).toBeInTheDocument();
      expect(screen.getByText('Departure Time')).toBeInTheDocument();
      expect(screen.getByText('Price: High to Low')).toBeInTheDocument();
    });

    it('calls onChange with updated sortBy when a sorting button is clicked', () => {
      const handleChange = vi.fn();
      render(<TrainFilterPanel sortBy="cheapest" onChange={handleChange} />);

      fireEvent.click(screen.getByText('Fastest Duration'));

      expect(handleChange).toHaveBeenCalledWith({
        sortBy: 'fastest',
        trainType: 'all',
        maxPrice: null,
        maxDurationMinutes: null,
      });
    });

    it('calls onChange with selected trainType from backend TrainType enum', () => {
      const handleChange = vi.fn();
      render(<TrainFilterPanel trainType="all" onChange={handleChange} />);

      const select = screen.getByLabelText(/train category/i);
      fireEvent.change(select, { target: { value: 'VANDE_BHARAT' } });

      expect(handleChange).toHaveBeenCalledWith({
        sortBy: 'cheapest',
        trainType: 'VANDE_BHARAT',
        maxPrice: null,
        maxDurationMinutes: null,
      });
    });

    it('handles maximum fare slider changes and clear button', () => {
      const handleChange = vi.fn();
      render(<TrainFilterPanel maxPrice={3500} onChange={handleChange} />);

      expect(screen.getByText('₹3,500')).toBeInTheDocument();

      const clearBtn = screen.getByRole('button', { name: /clear/i });
      fireEvent.click(clearBtn);

      expect(handleChange).toHaveBeenCalledWith({
        sortBy: 'cheapest',
        trainType: 'all',
        maxPrice: null,
        maxDurationMinutes: null,
      });
    });

    it('handles maximum duration slider changes', () => {
      const handleChange = vi.fn();
      render(<TrainFilterPanel maxDurationMinutes={960} onChange={handleChange} />);

      expect(screen.getByText('Up to 16h')).toBeInTheDocument();

      const durationSlider = screen.getByLabelText(/max journey duration/i);
      fireEvent.change(durationSlider, { target: { value: '720' } });

      expect(handleChange).toHaveBeenCalledWith({
        sortBy: 'cheapest',
        trainType: 'all',
        maxPrice: null,
        maxDurationMinutes: 720,
      });
    });

    it('resets all filters when Reset All is clicked', () => {
      const handleReset = vi.fn();
      render(
        <TrainFilterPanel
          sortBy="fastest"
          trainType="RAJDHANI"
          maxPrice={4000}
          maxDurationMinutes={900}
          onChange={vi.fn()}
          onResetFilters={handleReset}
        />
      );

      const resetBtn = screen.getByRole('button', { name: /reset all/i });
      fireEvent.click(resetBtn);

      expect(handleReset).toHaveBeenCalledTimes(1);
    });
  });
});
