import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import apiClient from '../services/api';
import {
  searchStations,
  searchTrains,
  getTrainDetails,
} from '../services/trainService';
import defaultTrainService from '../services/trainService';

// Mock the shared apiClient
vi.mock('../services/api', () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    interceptors: {
      request: { use: vi.fn() },
      response: { use: vi.fn() },
    },
  },
}));

describe('Smart Train API Client Service (trainService.js)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  // 1. Station suggestions request and query parameter
  describe('searchStations', () => {
    it('calls GET /trains/stations with the q query parameter', async () => {
      const mockStations = [
        {
          code: 'NDLS',
          name: 'New Delhi',
          cityName: 'Delhi',
          state: 'Delhi',
          zone: 'NR',
          displayName: 'NDLS - New Delhi (Delhi)',
        },
      ];
      apiClient.get.mockResolvedValueOnce({ data: mockStations });

      const result = await searchStations('del');

      expect(apiClient.get).toHaveBeenCalledTimes(1);
      expect(apiClient.get).toHaveBeenCalledWith('/trains/stations', {
        params: { q: 'del' },
      });
      expect(result).toEqual(mockStations);
    });

    it('handles blank or omitted query safely without sending empty q param', async () => {
      apiClient.get.mockResolvedValueOnce({ data: [] });

      const result = await searchStations('');

      expect(apiClient.get).toHaveBeenCalledWith('/trains/stations', {
        params: {},
      });
      expect(result).toEqual([]);
    });

    // 2. AbortSignal forwarding in searchStations
    it('forwards AbortSignal to apiClient.get in searchStations', async () => {
      const controller = new AbortController();
      apiClient.get.mockResolvedValueOnce({ data: [] });

      await searchStations('mumbai', controller.signal);

      expect(apiClient.get).toHaveBeenCalledWith('/trains/stations', {
        params: { q: 'mumbai' },
        signal: controller.signal,
      });
    });
  });

  // 3 & 4 & 5. Train search parameters, optional filters mapping, and omission of empty values
  describe('searchTrains', () => {
    const mockResponseDto = {
      fromStation: { code: 'NDLS', name: 'New Delhi' },
      toStation: { code: 'MMCT', name: 'Mumbai Central' },
      journeyDate: '2026-12-01',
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
          runsOnDays: ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'],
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
          ],
        },
      ],
      alternativeSuggestions: [],
      dataSource: {
        sourceType: 'SCHEDULE_BENCHMARK',
        providerName: 'CompareHub Railway Schedule Benchmark Engine',
        retrievedAt: '2026-11-29T17:00:00Z',
        isLiveData: false,
        freshnessInfo: 'Benchmark schedule data loaded from verified Indian Railways timetables',
        disclaimer: 'Schedules and fares are illustrative estimates for planning purposes.',
      },
    };

    it('calls GET /trains/search with required parameters correctly normalized', async () => {
      apiClient.get.mockResolvedValueOnce({ data: mockResponseDto });

      const result = await searchTrains({
        from: 'ndls',
        to: 'mmct',
        date: '2026-12-01',
      });

      expect(apiClient.get).toHaveBeenCalledTimes(1);
      expect(apiClient.get).toHaveBeenCalledWith('/trains/search', {
        params: {
          from: 'NDLS',
          to: 'MMCT',
          date: '2026-12-01',
        },
      });
      expect(result).toEqual(mockResponseDto);
    });

    it('maps all optional filters when provided (travelClass, trainType, sortBy, maxDurationMinutes, maxPrice)', async () => {
      apiClient.get.mockResolvedValueOnce({ data: mockResponseDto });

      await searchTrains({
        from: 'NDLS',
        to: 'MMCT',
        date: '2026-12-01',
        travelClass: '3A',
        trainType: 'RAJDHANI',
        sortBy: 'fastest',
        maxDurationMinutes: 1000,
        maxPrice: 3500,
      });

      expect(apiClient.get).toHaveBeenCalledWith('/trains/search', {
        params: {
          from: 'NDLS',
          to: 'MMCT',
          date: '2026-12-01',
          travelClass: '3A',
          trainType: 'RAJDHANI',
          sortBy: 'fastest',
          maxDurationMinutes: 1000,
          maxPrice: 3500,
        },
      });
    });

    it('omits optional parameters when they are undefined, null, empty string, or "all"', async () => {
      apiClient.get.mockResolvedValueOnce({ data: mockResponseDto });

      await searchTrains({
        from: 'NDLS',
        to: 'MMCT',
        date: '2026-12-01',
        travelClass: 'all',
        trainType: '',
        sortBy: null,
        maxDurationMinutes: undefined,
        maxPrice: '',
      });

      expect(apiClient.get).toHaveBeenCalledWith('/trains/search', {
        params: {
          from: 'NDLS',
          to: 'MMCT',
          date: '2026-12-01',
        },
      });
    });

    // 2. AbortSignal forwarding in searchTrains
    it('forwards AbortSignal to apiClient.get in searchTrains', async () => {
      const controller = new AbortController();
      apiClient.get.mockResolvedValueOnce({ data: mockResponseDto });

      await searchTrains(
        { from: 'NDLS', to: 'MMCT', date: '2026-12-01' },
        controller.signal
      );

      expect(apiClient.get).toHaveBeenCalledWith('/trains/search', {
        params: {
          from: 'NDLS',
          to: 'MMCT',
          date: '2026-12-01',
        },
        signal: controller.signal,
      });
    });
  });

  // 6. Train details request path
  describe('getTrainDetails', () => {
    const mockDetailsDto = {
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
      runsOnDays: ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'],
      stops: [
        {
          stopSequence: 1,
          stationCode: 'NDLS',
          stationName: 'New Delhi',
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

    it('calls GET /trains/{trainNumber} with encoded train number', async () => {
      apiClient.get.mockResolvedValueOnce({ data: mockDetailsDto });

      const result = await getTrainDetails('12952');

      expect(apiClient.get).toHaveBeenCalledTimes(1);
      expect(apiClient.get).toHaveBeenCalledWith('/trains/12952', {});
      expect(result).toEqual(mockDetailsDto);
      expect(result.stops).toHaveLength(3);
      expect(result.pantryCarAvailable).toBe(true);
    });

    // 2. AbortSignal forwarding in getTrainDetails
    it('forwards AbortSignal to apiClient.get in getTrainDetails', async () => {
      const controller = new AbortController();
      apiClient.get.mockResolvedValueOnce({ data: mockDetailsDto });

      await getTrainDetails('12952', controller.signal);

      expect(apiClient.get).toHaveBeenCalledWith('/trains/12952', {
        signal: controller.signal,
      });
    });
  });

  // 7. Successful response handling and backend DTO property accuracy
  describe('Response DTO structure and property preservation', () => {
    it('preserves isFastest, isCheapest, and isLiveData property conventions without modification', async () => {
      const mockTrain = {
        trainNumber: '12004',
        trainName: 'Lucknow Swarna Shatabdi',
        trainType: 'SHATABDI',
        isFastest: true,
        isCheapest: false,
        cheapestFare: 1165.0,
      };
      const mockData = {
        trains: [mockTrain],
        dataSource: {
          sourceType: 'SCHEDULE_BENCHMARK',
          isLiveData: false,
          disclaimer: 'Benchmark estimate',
        },
      };
      apiClient.get.mockResolvedValueOnce({ data: mockData });

      const res = await searchTrains({ from: 'NDLS', to: 'LKO', date: '2026-12-02' });

      expect(res.trains[0].isFastest).toBe(true);
      expect(res.trains[0].isCheapest).toBe(false);
      expect(res.dataSource.isLiveData).toBe(false);
      expect(res.dataSource.sourceType).toBe('SCHEDULE_BENCHMARK');
    });
  });

  // 8. API error propagation
  describe('Error propagation', () => {
    it('propagates 400 Bad Request error without swallowing it', async () => {
      const apiError = {
        message: 'Origin station code is required',
        status: 400,
        validationErrors: { from: 'must not be blank' },
      };
      apiClient.get.mockRejectedValueOnce(apiError);

      await expect(
        searchTrains({ from: '', to: 'MMCT', date: '2026-12-01' })
      ).rejects.toEqual(apiError);
    });

    it('propagates 404 ResourceNotFoundException for unknown train number', async () => {
      const notFoundError = {
        message: 'Train not found with number: 99999',
        status: 404,
      };
      apiClient.get.mockRejectedValueOnce(notFoundError);

      await expect(getTrainDetails('99999')).rejects.toEqual(notFoundError);
    });

    it('propagates network or timeout errors without replacing with empty results', async () => {
      const networkError = new Error('Network Error');
      apiClient.get.mockRejectedValueOnce(networkError);

      await expect(searchStations('del')).rejects.toThrow('Network Error');
    });
  });

  // 9. Integration rules: shared apiClient usage & exports
  describe('Shared client conventions and exports', () => {
    it('exports all methods both as named exports and default export object', () => {
      expect(typeof searchStations).toBe('function');
      expect(typeof searchTrains).toBe('function');
      expect(typeof getTrainDetails).toBe('function');

      expect(defaultTrainService.searchStations).toBe(searchStations);
      expect(defaultTrainService.searchTrains).toBe(searchTrains);
      expect(defaultTrainService.getTrainDetails).toBe(getTrainDetails);
    });
  });
});
