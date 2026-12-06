import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import LaptopsPage from '../pages/LaptopsPage';
import LaptopCard from '../components/laptops/LaptopCard';
import LaptopComparisonModal from '../components/laptops/LaptopComparisonModal';
import * as laptopService from '../services/laptopService';

vi.mock('../services/laptopService');

const mockCatalogueOnlyLaptop = {
  id: 201,
  name: 'ThinkPad X1 Carbon Gen 12',
  brand: 'Lenovo',
  category: 'Laptops',
  catalogueOnly: true,
  lowestVerifiedPrice: null,
  verifiedOfferCount: 0,
  specs: {
    model: 'ThinkPad X1 Carbon Gen 12',
    processorManufacturer: 'Intel',
    processorModel: 'Intel Core Ultra 7',
    ramGb: 32,
    storageGb: 1024,
    storageType: 'SSD',
    screenSizeInches: 14.0,
    weightKg: 1.09,
    launchYear: 2024,
  },
};

const mockPricedLaptop = {
  id: 202,
  name: 'Apple MacBook Air M3',
  brand: 'Apple',
  category: 'Laptops',
  catalogueOnly: false,
  lowestVerifiedPrice: 144900,
  cheapestMerchant: 'Amazon',
  verifiedOfferCount: 2,
  specs: {
    model: 'MacBook Air M3',
    processorManufacturer: 'Apple',
    processorModel: 'Apple M3',
    ramGb: 16,
    storageGb: 512,
    storageType: 'SSD',
    screenSizeInches: 15.3,
    weightKg: 1.51,
    launchYear: 2024,
  },
};

const mockResponse = {
  query: '',
  sortBy: 'relevance',
  page: 1,
  pageSize: 12,
  totalItems: 2,
  totalPages: 1,
  hasMore: false,
  items: [mockCatalogueOnlyLaptop, mockPricedLaptop],
  facets: {
    brands: [
      { value: 'Lenovo', count: 1 },
      { value: 'Apple', count: 1 },
    ],
    processorManufacturers: [
      { value: 'Intel', count: 1 },
      { value: 'Apple', count: 1 },
    ],
    ramOptions: [
      { value: '32GB', count: 1 },
      { value: '16GB', count: 1 },
    ],
    storageOptions: [
      { value: '1TB', count: 1 },
      { value: '512GB', count: 1 },
    ],
    storageTypes: [{ value: 'SSD', count: 2 }],
    gpuTypes: [],
    screenSizes: [],
    displayResolutions: [],
    refreshRates: [],
    operatingSystems: [],
    priceRanges: [
      { id: '120k-180k', label: '₹1,20,000 – ₹1,80,000', minPrice: 120001, maxPrice: 180000, count: 1 },
    ],
  },
  catalogueSources: [
    { source: 'WIKIDATA', configured: true, license: 'CC0 1.0 Universal (Public Domain)' },
  ],
  statusMessage: 'Showing 2 of 2 laptops',
};

describe('Laptops Category Integration', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    laptopService.searchLaptops.mockResolvedValue(mockResponse);
    laptopService.compareLaptops.mockResolvedValue({
      laptops: [mockCatalogueOnlyLaptop, mockPricedLaptop],
      hasDifferences: true,
      summary: 'Comparing 2 laptop(s).',
      rows: [
        { section: 'Identity', label: 'Brand', key: 'brand', differs: true, values: { 201: 'Lenovo', 202: 'Apple' } },
        { section: 'Battery & Physical', label: 'Battery', key: 'battery', differs: false, values: { 201: 'Not available', 202: '52.6 Wh' } },
      ],
    });
  });

  it('renders LaptopsPage with search, dynamic filters, catalogue-only and priced cards', async () => {
    render(
      <MemoryRouter>
        <LaptopsPage />
      </MemoryRouter>
    );

    expect(screen.getByText(/Laptops Catalogue & Comparison/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('ThinkPad X1 Carbon Gen 12')).toBeInTheDocument();
      expect(screen.getByText('Apple MacBook Air M3')).toBeInTheDocument();
    });

    expect(screen.getByText('Live price currently unavailable')).toBeInTheDocument();
    expect(screen.getByText('₹1,44,900')).toBeInTheDocument();
  });

  it('triggers search and sorting API calls', async () => {
    render(
      <MemoryRouter>
        <LaptopsPage />
      </MemoryRouter>
    );

    await waitFor(() => expect(laptopService.searchLaptops).toHaveBeenCalledTimes(1));

    const searchInput = screen.getByLabelText('Search laptops');
    fireEvent.change(searchInput, { target: { value: 'MacBook' } });
    fireEvent.submit(searchInput.closest('form'));

    await waitFor(() => {
      expect(laptopService.searchLaptops).toHaveBeenLastCalledWith(
        expect.objectContaining({ query: 'MacBook' })
      );
    });

    const sortSelects = screen.getAllByLabelText('Sort laptops');
    fireEvent.change(sortSelects[0], { target: { value: 'price_asc' } });

    await waitFor(() => {
      expect(laptopService.searchLaptops).toHaveBeenLastCalledWith(
        expect.objectContaining({ sortBy: 'price_asc' })
      );
    });
  });

  it('selects two laptops and opens side-by-side comparison modal', async () => {
    render(
      <MemoryRouter>
        <LaptopsPage />
      </MemoryRouter>
    );

    await waitFor(() => expect(screen.getByText('ThinkPad X1 Carbon Gen 12')).toBeInTheDocument());

    fireEvent.click(screen.getByLabelText('Compare ThinkPad X1 Carbon Gen 12'));
    fireEvent.click(screen.getByLabelText('Compare Apple MacBook Air M3'));
    fireEvent.click(screen.getByRole('button', { name: /Compare Side-by-Side/i }));

    await waitFor(() => {
      expect(screen.getByText('Laptop Side-by-Side Comparison')).toBeInTheDocument();
      expect(screen.getByText('Not available')).toBeInTheDocument();
      expect(screen.getByText('52.6 Wh')).toBeInTheDocument();
    });
  });

  it('renders empty state and LaptopCard never displays ₹0', async () => {
    laptopService.searchLaptops.mockResolvedValue({ ...mockResponse, totalItems: 0, items: [] });

    render(
      <MemoryRouter>
        <LaptopsPage />
      </MemoryRouter>
    );

    await waitFor(() => expect(screen.getByText('No laptops found')).toBeInTheDocument());

    render(
      <MemoryRouter>
        <LaptopCard laptop={mockCatalogueOnlyLaptop} />
      </MemoryRouter>
    );
    expect(screen.queryByText('₹0')).not.toBeInTheDocument();
  });

  it('LaptopComparisonModal difference toggle works', () => {
    render(
      <MemoryRouter>
        <LaptopComparisonModal
          isOpen={true}
          onClose={() => {}}
          comparisonData={{
            laptops: [mockCatalogueOnlyLaptop, mockPricedLaptop],
            summary: 'Comparing 2 laptop(s).',
            rows: [
              { section: 'Identity', label: 'Brand', key: 'brand', differs: true, values: { 201: 'Lenovo', 202: 'Apple' } },
              { section: 'Storage', label: 'Storage Type', key: 'storageType', differs: false, values: { 201: 'SSD', 202: 'SSD' } },
            ],
          }}
        />
      </MemoryRouter>
    );

    expect(screen.getByText('Storage Type')).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText(/Highlight differences only/i));
    expect(screen.queryByText('Storage Type')).not.toBeInTheDocument();
    expect(screen.getByText('Brand')).toBeInTheDocument();
  });
});
