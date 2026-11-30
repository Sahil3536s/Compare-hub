import apiClient from './api';

/**
 * Autocomplete station suggestions by query text.
 * Calls GET /trains/stations?q={query}
 *
 * @param {string} [query=''] - The search text (station name, city, or station code).
 * @param {AbortSignal} [signal] - Optional AbortController signal for cancellation.
 * @returns {Promise<Array<Object>>} List of TrainStationDto objects.
 */
export const searchStations = async (query = '', signal) => {
  const trimmed = typeof query === 'string' ? query.trim() : '';
  const params = {};
  if (trimmed) {
    params.q = trimmed;
  }

  const config = { params };
  if (signal) {
    config.signal = signal;
  }

  const response = await apiClient.get('/trains/stations', config);
  return response.data;
};

/**
 * Search trains between two stations for a journey date with optional filters and sorting.
 * Calls GET /trains/search
 *
 * @param {Object} params - Search parameters.
 * @param {string} params.from - Origin station code (e.g. 'NDLS'). Required.
 * @param {string} params.to - Destination station code (e.g. 'MMCT'). Required.
 * @param {string} params.date - Journey date (YYYY-MM-DD). Required.
 * @param {string} [params.travelClass] - Travel class filter (e.g. '3A', '2A', 'SL').
 * @param {string} [params.trainType] - Train type filter (e.g. 'VANDE_BHARAT', 'RAJDHANI').
 * @param {string} [params.sortBy] - Sort criteria ('cheapest', 'fastest', 'departure', 'price_desc').
 * @param {number} [params.maxDurationMinutes] - Maximum journey duration in minutes.
 * @param {number} [params.maxPrice] - Maximum price limit.
 * @param {AbortSignal} [signal] - Optional AbortController signal for request cancellation.
 * @returns {Promise<Object>} TrainSearchResponseDto response.
 */
export const searchTrains = async (
  {
    from,
    to,
    date,
    travelClass,
    trainType,
    sortBy,
    maxDurationMinutes,
    maxPrice,
  } = {},
  signal
) => {
  const params = {};

  if (from !== undefined && from !== null && String(from).trim() !== '') {
    params.from = String(from).trim().toUpperCase();
  }
  if (to !== undefined && to !== null && String(to).trim() !== '') {
    params.to = String(to).trim().toUpperCase();
  }
  if (date !== undefined && date !== null && String(date).trim() !== '') {
    params.date = String(date).trim();
  }
  if (travelClass !== undefined && travelClass !== null && String(travelClass).trim() !== '' && travelClass !== 'all') {
    params.travelClass = String(travelClass).trim();
  }
  if (trainType !== undefined && trainType !== null && String(trainType).trim() !== '' && trainType !== 'all') {
    params.trainType = String(trainType).trim();
  }
  if (sortBy !== undefined && sortBy !== null && String(sortBy).trim() !== '') {
    params.sortBy = String(sortBy).trim();
  }
  if (maxDurationMinutes !== undefined && maxDurationMinutes !== null && maxDurationMinutes !== '') {
    const parsedDuration = Number(maxDurationMinutes);
    if (!Number.isNaN(parsedDuration)) {
      params.maxDurationMinutes = parsedDuration;
    }
  }
  if (maxPrice !== undefined && maxPrice !== null && maxPrice !== '') {
    const parsedPrice = Number(maxPrice);
    if (!Number.isNaN(parsedPrice)) {
      params.maxPrice = parsedPrice;
    }
  }

  const config = { params };
  if (signal) {
    config.signal = signal;
  }

  const response = await apiClient.get('/trains/search', config);
  return response.data;
};

/**
 * Retrieve complete schedule, stops, and amenities for a specific train number.
 * Calls GET /trains/{trainNumber}
 *
 * @param {string} trainNumber - The 5-digit train number (e.g. '12952').
 * @param {AbortSignal} [signal] - Optional AbortController signal for cancellation.
 * @returns {Promise<Object>} TrainDetailsDto response.
 */
export const getTrainDetails = async (trainNumber, signal) => {
  const normalizedNumber = typeof trainNumber === 'string' ? trainNumber.trim() : String(trainNumber || '').trim();
  const config = {};
  if (signal) {
    config.signal = signal;
  }

  const response = await apiClient.get(`/trains/${encodeURIComponent(normalizedNumber)}`, config);
  return response.data;
};

export default {
  searchStations,
  searchTrains,
  getTrainDetails,
};
