import apiClient from './api';

export const searchLaptops = async ({
  query = '',
  brand = '',
  minPrice = '',
  maxPrice = '',
  processorManufacturer = '',
  processorFamily = '',
  ramGb = '',
  storageGb = '',
  storageType = '',
  gpuType = '',
  gpuModel = '',
  minScreenSize = '',
  displayResolution = '',
  minRefreshRate = '',
  os = '',
  maxWeightKg = '',
  touchscreen = '',
  inStock = '',
  sortBy = 'relevance',
  page = 1,
  pageSize = 12,
} = {}) => {
  const params = { page, pageSize, sortBy };
  if (query && query.trim()) params.q = query.trim();
  if (brand && brand !== 'all') params.brand = brand;
  if (minPrice !== '' && minPrice !== null && minPrice !== undefined) params.minPrice = minPrice;
  if (maxPrice !== '' && maxPrice !== null && maxPrice !== undefined) params.maxPrice = maxPrice;
  if (processorManufacturer && processorManufacturer !== 'all') params.processorManufacturer = processorManufacturer;
  if (processorFamily && processorFamily !== 'all') params.processorFamily = processorFamily;
  if (ramGb && ramGb !== 'all') params.ramGb = String(ramGb).replace(/[^0-9]/g, '');
  if (storageGb && storageGb !== 'all') {
    const raw = String(storageGb).toUpperCase();
    const num = parseInt(raw.replace(/[^0-9]/g, ''), 10);
    if (!isNaN(num)) params.storageGb = raw.includes('TB') ? num * 1024 : num;
  }
  if (storageType && storageType !== 'all') params.storageType = storageType;
  if (gpuType && gpuType !== 'all') params.gpuType = gpuType;
  if (gpuModel && gpuModel !== 'all') params.gpuModel = gpuModel;
  if (minScreenSize) params.minScreenSize = minScreenSize;
  if (displayResolution && displayResolution !== 'all') params.displayResolution = displayResolution;
  if (minRefreshRate) params.minRefreshRate = minRefreshRate;
  if (os && os !== 'all') params.os = os;
  if (maxWeightKg) params.maxWeightKg = maxWeightKg;
  if (touchscreen === true) params.touchscreen = true;
  if (inStock === true) params.inStock = true;

  const response = await apiClient.get('/laptops', { params });
  return response.data;
};

export const compareLaptops = async (ids = []) => {
  if (!ids || ids.length === 0) return null;
  const response = await apiClient.get('/laptops/compare', {
    params: { ids: ids.join(',') },
  });
  return response.data;
};

export const getLaptopRecommendations = async (criteria = {}) => {
  const params = {};
  Object.entries(criteria).forEach(([key, val]) => {
    if (val !== '' && val !== null && val !== undefined && val !== 'all' && val !== false) {
      params[key] = val;
    }
  });
  const response = await apiClient.get('/laptops/recommendations', { params });
  return response.data;
};

export const syncLaptopCatalogue = async (query = '', limit = 25) => {
  const response = await apiClient.post('/laptops/catalogue/sync', null, {
    params: { q: query, limit },
  });
  return response.data;
};
