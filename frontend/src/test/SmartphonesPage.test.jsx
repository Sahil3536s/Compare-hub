import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import SmartphonesPage from '../pages/SmartphonesPage';
import SmartphoneCard from '../components/smartphones/SmartphoneCard';
import SmartphoneComparisonModal from '../components/smartphones/SmartphoneComparisonModal';
import * as smartphoneService from '../services/smartphoneService';

vi.mock('../services/smartphoneService');

const mockCatalogueOnlyPhone = {
  id: 101,
  name: 'Nothing Phone (3) (12GB, 256GB)',
  brand: 'Nothing',
  category: 'Smartphones',
  catalogueOnly: true,
  lowestVerifiedPrice: null,
  verifiedOfferCount: 0,
  specs: {
    model: 'Phone (3)',
    ram: '12GB',
    storage: '256GB',
    networkType: '5G',
    processor: 'Snapdragon 8s Gen 3',
    displaySizeInches: 6.7,
    refreshRateHz: 120,
    launchYear: 2025,
  },
};

const mockPricedPhone = {
  id: 102,
  name: 'OnePlus 13 (12GB, 256GB)',
  brand: 'OnePlus',
  category: 'Smartphones',
  catalogueOnly: false,
  lowestVerifiedPrice: 69999,
  cheapestMerchant: 'Amazon',
  verifiedOfferCount: 2,
  specs: {
    model: 'OnePlus 13',
    ram: '12GB',
    storage: '256GB',
    networkType: '5G',
    processor: 'Snapdragon 8 Elite',
    displaySizeInches: 6.82,
    refreshRateHz: 120,
    launchYear: 2025,
  },
};

const mockSearchResponse = {
  query: '',
  sortBy: 'relevance',
  page: 1,
  pageSize: 12,
  totalItems: 2,
  totalPages: 1,
  hasMore: false,
  items: [mockCatalogueOnlyPhone, mockPricedPhone],
  facets: {
    brands: [
      { value: 'Nothing', count: 1 },
      { value: 'OnePlus', count: 1 },
    ],
    ramOptions: [{ value: '12GB', count: 2 }],
    storageOptions: [{ value: '256GB', count: 2 }],
    networkOptions: [{ value: '5G', count: 2 }],
    displayTypes: [],
    refreshRates: [{ value: '120Hz', count: 2 }],
    operatingSystems: [],
    colors: [],
    launchYears: [{ value: '2025', count: 2 }],
    processors: [],
    priceRanges: [
      { id: '60k-80k', label: '₹60,000 – ₹80,000', minPrice: 60001, maxPrice: 80000, count: 1 },
    ],
  },
  catalogueSources: [
    { source: 'WIKIDATA', configured: true, license: 'CC0 1.0 Universal (Public Domain)' },
  ],
  statusMessage: 'Showing 2 of 2 smartphones',
};

describe('Smartphones Category Integration', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    smartphoneService.searchSmartphones.mockResolvedValue(mockSearchResponse);
    smartphoneService.compareSmartphones.mockResolvedValue({
      smartphones: [mockCatalogueOnlyPhone, mockPricedPhone],
      hasDifferences: true,
      summary: 'Comparing 2 smartphone(s).',
      rows: [
        {
          section: 'Identity',
          label: 'Brand',
          key: 'brand',
          differs: true,
          values: { 101: 'Nothing', 102: 'OnePlus' },
        },
        {
          section: 'Battery & Charging',
          label: 'Battery Capacity',
          key: 'battery',
          differs: false,
          values: { 101: 'Not available', 102: '6000 mAh' },
        },
      ],
    });
  });

  it('renders SmartphonesPage with search, dynamic filters, and both catalogue-only and priced cards', async () => {
    render(
      <MemoryRouter>
        <SmartphonesPage />
      </MemoryRouter>
    );

    expect(screen.getByText(/Smartphones Catalogue & Comparison/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('Nothing Phone (3) (12GB, 256GB)')).toBeInTheDocument();
      expect(screen.getByText('OnePlus 13 (12GB, 256GB)')).toBeInTheDocument();
    });

    // Catalogue-only card shows honest empty offer message, never ₹0
    expect(screen.getByText('Live price currently unavailable')).toBeInTheDocument();
    // Priced card shows formatted lowest verified price
    expect(screen.getByText('₹69,999')).toBeInTheDocument();
  });

  it('triggers search and sorting API calls with updated parameters', async () => {
    render(
      <MemoryRouter>
        <SmartphonesPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(smartphoneService.searchSmartphones).toHaveBeenCalledTimes(1);
    });

    const searchInput = screen.getByLabelText('Search smartphones');
    fireEvent.change(searchInput, { target: { value: 'OnePlus 13' } });
    fireEvent.submit(searchInput.closest('form'));

    await waitFor(() => {
      expect(smartphoneService.searchSmartphones).toHaveBeenLastCalledWith(
        expect.objectContaining({ query: 'OnePlus 13' })
      );
    });

    const sortSelects = screen.getAllByLabelText('Sort smartphones');
    fireEvent.change(sortSelects[0], { target: { value: 'price_asc' } });

    await waitFor(() => {
      expect(smartphoneService.searchSmartphones).toHaveBeenLastCalledWith(
        expect.objectContaining({ sortBy: 'price_asc' })
      );
    });
  });

  it('selects two smartphones and opens side-by-side comparison modal', async () => {
    render(
      <MemoryRouter>
        <SmartphonesPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Nothing Phone (3) (12GB, 256GB)')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByLabelText('Compare Nothing Phone (3) (12GB, 256GB)'));
    fireEvent.click(screen.getByLabelText('Compare OnePlus 13 (12GB, 256GB)'));

    const openCompareBtn = screen.getByRole('button', { name: /Compare Side-by-Side/i });
    fireEvent.click(openCompareBtn);

    await waitFor(() => {
      expect(screen.getByText('Smartphone Side-by-Side Comparison')).toBeInTheDocument();
      expect(screen.getByText('Not available')).toBeInTheDocument();
      expect(screen.getByText('6000 mAh')).toBeInTheDocument();
    });
  });

  it('renders honest empty state when catalogue has no matching smartphones', async () => {
    smartphoneService.searchSmartphones.mockResolvedValue({
      ...mockSearchResponse,
      totalItems: 0,
      items: [],
      statusMessage: 'No smartphones matched.',
    });

    render(
      <MemoryRouter>
        <SmartphonesPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('No smartphones found')).toBeInTheDocument();
    });
  });

  it('SmartphoneCard never displays ₹0 for catalogue-only phone', () => {
    render(
      <MemoryRouter>
        <SmartphoneCard smartphone={mockCatalogueOnlyPhone} />
      </MemoryRouter>
    );
    expect(screen.getByText('Live price currently unavailable')).toBeInTheDocument();
    expect(screen.queryByText('₹0')).not.toBeInTheDocument();
  });

  it('SmartphoneComparisonModal handles difference filter', () => {
    render(
      <MemoryRouter>
        <SmartphoneComparisonModal
          isOpen={true}
          onClose={() => {}}
          comparisonData={{
            smartphones: [mockCatalogueOnlyPhone, mockPricedPhone],
            summary: 'Comparing 2 smartphone(s).',
            rows: [
              { section: 'Identity', label: 'Brand', key: 'brand', differs: true, values: { 101: 'Nothing', 102: 'OnePlus' } },
              { section: 'Memory', label: 'RAM', key: 'ram', differs: false, values: { 101: '12GB', 102: '12GB' } },
            ],
          }}
        />
      </MemoryRouter>
    );

    expect(screen.getByText('RAM')).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText(/Highlight differences only/i));
    expect(screen.queryByText('RAM')).not.toBeInTheDocument();
    expect(screen.getByText('Brand')).toBeInTheDocument();
  });
});
