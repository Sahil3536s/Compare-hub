import apiClient from './api';

export const searchSmartphones = async ({
  query = '',
  brand = '',
  minPrice = '',
  maxPrice = '',
  ram = '',
  storage = '',
  network = '',
  displayType = '',
  minDisplaySize = '',
  minRefreshRate = '',
  minBattery = '',
  minChargingSpeed = '',
  os = '',
  color = '',
  launchYear = '',
  processor = '',
  inStock = '',
  sortBy = 'relevance',
  page = 1,
  pageSize = 20,
} = {}) => {
  const params = { page, pageSize, sortBy };
  if (query && query.trim()) params.q = query.trim();
  if (brand && brand !== 'all') params.brand = brand;
  if (minPrice !== '' && minPrice !== null && minPrice !== undefined) params.minPrice = minPrice;
  if (maxPrice !== '' && maxPrice !== null && maxPrice !== undefined) params.maxPrice = maxPrice;
  if (ram && ram !== 'all') params.ram = ram;
  if (storage && storage !== 'all') params.storage = storage;
  if (network && network !== 'all') params.network = network;
  if (displayType && displayType !== 'all') params.displayType = displayType;
  if (minDisplaySize) params.minDisplaySize = minDisplaySize;
  if (minRefreshRate) params.minRefreshRate = minRefreshRate;
  if (minBattery) params.minBattery = minBattery;
  if (minChargingSpeed) params.minChargingSpeed = minChargingSpeed;
  if (os && os !== 'all') params.os = os;
  if (color && color !== 'all') params.color = color;
  if (launchYear && launchYear !== 'all') params.launchYear = launchYear;
  if (processor && processor !== 'all') params.processor = processor;
  if (inStock !== '' && inStock !== undefined) params.inStock = inStock;

  const response = await apiClient.get('/smartphones', { params });
  return response.data;
};

export const compareSmartphones = async (ids = []) => {
  if (!ids || ids.length === 0) return null;
  const response = await apiClient.get('/smartphones/compare', {
    params: { ids: ids.join(',') },
  });
  return response.data;
};

export const getSmartphoneRecommendations = async (criteria = {}) => {
  const params = {};
  Object.entries(criteria).forEach(([key, val]) => {
    if (val !== '' && val !== null && val !== undefined && val !== 'all' && val !== false) {
      params[key] = val;
    }
  });
  const response = await apiClient.get('/smartphones/recommendations', { params });
  return response.data;
};

export const getSmartphoneCatalogueSources = async () => {
  const response = await apiClient.get('/smartphones/sources');
  return response.data;
};

export const syncSmartphoneCatalogue = async (query = '', limit = 25) => {
  const response = await apiClient.post('/smartphones/catalogue/sync', null, {
    params: { q: query, limit },
  });
  return response.data;
};
