import React, { useState, useEffect, useCallback } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  searchLaptops,
  compareLaptops,
  getLaptopRecommendations,
  syncLaptopCatalogue,
} from '../services/laptopService';
import LaptopCard from '../components/laptops/LaptopCard';
import LaptopFilterPanel from '../components/laptops/LaptopFilterPanel';
import LaptopComparisonModal from '../components/laptops/LaptopComparisonModal';
import LoadingSkeleton from '../components/LoadingSkeleton';
import ErrorState from '../components/ErrorState';
import EmptyState from '../components/EmptyState';

const SORT_OPTIONS = [
  { id: 'relevance', label: 'Relevance' },
  { id: 'price_asc', label: 'Lowest Verified Price' },
  { id: 'price_desc', label: 'Highest Verified Price' },
  { id: 'newest', label: 'Newest Launch Year' },
  { id: 'ram_desc', label: 'RAM (High to Low)' },
  { id: 'storage_desc', label: 'Storage (High to Low)' },
  { id: 'screen_desc', label: 'Display Size' },
  { id: 'weight_asc', label: 'Lightest Weight' },
];

const INITIAL_FILTERS = {
  brand: 'all',
  priceRangeId: null,
  minPrice: '',
  maxPrice: '',
  processorManufacturer: 'all',
  ramGb: 'all',
  storageGb: 'all',
  storageType: 'all',
  gpuType: 'all',
  minScreenSize: 'all',
  displayResolution: 'all',
  minRefreshRate: 'all',
  os: 'all',
  maxWeightKg: '',
  touchscreen: false,
  inStockOnly: false,
};

export const LaptopsPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const [query, setQuery] = useState(searchParams.get('q') || '');
  const [searchInput, setSearchInput] = useState(searchParams.get('q') || '');
  const [filters, setFilters] = useState(INITIAL_FILTERS);
  const [sortBy, setSortBy] = useState('relevance');
  const [page, setPage] = useState(1);

  const [items, setItems] = useState([]);
  const [facets, setFacets] = useState({});
  const [totalItems, setTotalItems] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [catalogueSources, setCatalogueSources] = useState([]);
  const [statusMessage, setStatusMessage] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const [mobileFiltersOpen, setMobileFiltersOpen] = useState(false);

  const [selectedForCompare, setSelectedForCompare] = useState([]);
  const [comparisonOpen, setComparisonOpen] = useState(false);
  const [comparisonData, setComparisonData] = useState(null);
  const [comparisonLoading, setComparisonLoading] = useState(false);
  const [comparisonError, setComparisonError] = useState(null);

  const [recOpen, setRecOpen] = useState(false);
  const [recCriteria, setRecCriteria] = useState({
    maxBudget: '',
    minRamGb: '',
    minStorageGb: '',
    maxWeightKg: '',
    requireDedicatedGpu: false,
    requireTouchscreen: false,
  });
  const [recommendations, setRecommendations] = useState([]);
  const [recLoading, setRecLoading] = useState(false);

  const [syncing, setSyncing] = useState(false);
  const [syncNotice, setSyncNotice] = useState('');

  const fetchLaptops = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await searchLaptops({
        query,
        brand: filters.brand,
        minPrice: filters.minPrice,
        maxPrice: filters.maxPrice,
        processorManufacturer: filters.processorManufacturer,
        ramGb: filters.ramGb,
        storageGb: filters.storageGb,
        storageType: filters.storageType,
        gpuType: filters.gpuType,
        minScreenSize: filters.minScreenSize !== 'all' ? filters.minScreenSize : '',
        displayResolution: filters.displayResolution,
        minRefreshRate: filters.minRefreshRate !== 'all' ? filters.minRefreshRate : '',
        os: filters.os,
        maxWeightKg: filters.maxWeightKg,
        touchscreen: filters.touchscreen,
        inStock: filters.inStockOnly ? true : '',
        sortBy,
        page,
        pageSize: 12,
      });
      setItems(data?.items || []);
      setFacets(data?.facets || {});
      setTotalItems(data?.totalItems ?? 0);
      setTotalPages(data?.totalPages ?? 1);
      setCatalogueSources(data?.catalogueSources || []);
      setStatusMessage(data?.statusMessage || '');
    } catch (err) {
      setError(err?.response?.data?.error || err.message || 'Failed to load laptops catalogue.');
      setItems([]);
    } finally {
      setLoading(false);
    }
  }, [query, filters, sortBy, page]);

  useEffect(() => {
    fetchLaptops();
  }, [fetchLaptops]);

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    setPage(1);
    setQuery(searchInput.trim());
    const next = new URLSearchParams(searchParams);
    if (searchInput.trim()) {
      next.set('q', searchInput.trim());
    } else {
      next.delete('q');
    }
    setSearchParams(next);
  };

  const handleFilterChange = (key, value) => {
    setPage(1);
    setFilters((prev) => ({
      ...prev,
      [key]: value,
      ...(key === 'minPrice' || key === 'maxPrice' ? { priceRangeId: null } : {}),
    }));
  };

  const handleSelectPriceRange = (bucket) => {
    setPage(1);
    if (!bucket) {
      setFilters((prev) => ({ ...prev, priceRangeId: null, minPrice: '', maxPrice: '' }));
    } else {
      setFilters((prev) => ({
        ...prev,
        priceRangeId: bucket.id,
        minPrice: bucket.minPrice ?? '',
        maxPrice: bucket.maxPrice ?? '',
      }));
    }
  };

  const handleResetFilters = () => {
    setPage(1);
    setFilters(INITIAL_FILTERS);
  };

  const activeFilterCount = [
    filters.brand !== 'all',
    Boolean(filters.minPrice),
    Boolean(filters.maxPrice),
    filters.processorManufacturer !== 'all',
    filters.ramGb !== 'all',
    filters.storageGb !== 'all',
    filters.storageType !== 'all',
    filters.gpuType !== 'all',
    filters.minScreenSize !== 'all',
    filters.displayResolution !== 'all',
    filters.minRefreshRate !== 'all',
    filters.os !== 'all',
    Boolean(filters.maxWeightKg),
    filters.touchscreen,
    filters.inStockOnly,
  ].filter(Boolean).length;

  const handleToggleCompare = (laptop) => {
    setSelectedForCompare((prev) => {
      const exists = prev.some((p) => p.id === laptop.id);
      if (exists) return prev.filter((p) => p.id !== laptop.id);
      if (prev.length >= 4) return prev;
      return [...prev, laptop];
    });
  };

  const handleOpenCompare = async () => {
    if (selectedForCompare.length < 2) return;
    setComparisonOpen(true);
    setComparisonLoading(true);
    setComparisonError(null);
    try {
      const res = await compareLaptops(selectedForCompare.map((p) => p.id));
      setComparisonData(res);
    } catch (err) {
      setComparisonError(err?.response?.data?.error || err.message || 'Unable to load comparison.');
    } finally {
      setComparisonLoading(false);
    }
  };

  const handleFetchRecommendations = async (e) => {
    if (e) e.preventDefault();
    setRecLoading(true);
    try {
      const res = await getLaptopRecommendations(recCriteria);
      setRecommendations(Array.isArray(res) ? res : []);
    } catch {
      setRecommendations([]);
    } finally {
      setRecLoading(false);
    }
  };

  const handleSyncCatalogue = async () => {
    setSyncing(true);
    setSyncNotice('');
    try {
      const res = await syncLaptopCatalogue(query, 25);
      setSyncNotice(
        `Sync complete from ${(res?.sourcesUsed || []).join(', ') || 'configured sources'}: `
        + `${res?.fetchedCount ?? res?.fetched ?? 0} fetched, `
        + `${res?.insertedCount ?? 0} inserted, `
        + `${res?.updatedCount ?? 0} updated, `
        + `${res?.skippedDuplicateCount ?? 0} skipped duplicates, `
        + `${res?.rejectedCount ?? 0} rejected.`
      );
      await fetchLaptops();
    } catch (err) {
      const status = err?.response?.status;
      if (status === 401 || status === 403) {
        setSyncNotice('Catalogue sync is restricted to authorized administrators.');
      } else {
        setSyncNotice(`Catalogue sync failed: ${err?.response?.data?.message || err.message}`);
      }
    } finally {
      setSyncing(false);
    }
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-6 sm:py-8 space-y-6">
      <div className="bg-white rounded-3xl border border-slate-200 p-5 sm:p-7 shadow-xs space-y-4">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div>
            <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-indigo-50 text-indigo-700 text-xs font-bold mb-2">
              <span>💻</span>
              <span>CompareHub Laptops</span>
            </div>
            <h1 className="text-2xl sm:text-3xl font-black text-slate-900 tracking-tight">
              Laptops Catalogue &amp; Comparison
            </h1>
            <p className="text-xs sm:text-sm text-slate-600 mt-1">
              Search verified laptop specifications, filter by processor, RAM, storage, GPU &amp; display, and compare models side-by-side.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setRecOpen((v) => !v)}
              className="px-4 py-2 rounded-xl text-xs font-bold bg-indigo-50 hover:bg-indigo-100 text-indigo-700 border border-indigo-200 transition cursor-pointer"
            >
              {recOpen ? 'Hide Recommendations' : '✨ Find Best Laptop'}
            </button>
            <button
              type="button"
              onClick={handleSyncCatalogue}
              disabled={syncing}
              className="px-4 py-2 rounded-xl text-xs font-bold bg-slate-100 hover:bg-slate-200 text-slate-700 border border-slate-200 transition cursor-pointer disabled:opacity-60"
            >
              {syncing ? 'Syncing Wikidata...' : '↻ Sync Open Catalogue'}
            </button>
          </div>
        </div>

        <form onSubmit={handleSearchSubmit} className="flex flex-col sm:flex-row gap-2.5">
          <input
            type="text"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Search e.g. MacBook Air 16GB, ThinkPad, Dell XPS 13, Asus Zenbook..."
            aria-label="Search laptops"
            className="flex-1 px-4 py-3 rounded-2xl border border-slate-200 bg-slate-50 focus:bg-white text-sm font-medium text-slate-900 focus:outline-hidden focus:ring-2 focus:ring-indigo-500"
          />
          <button
            type="submit"
            className="px-6 py-3 rounded-2xl bg-indigo-600 hover:bg-indigo-700 text-white text-sm font-bold transition shadow-xs cursor-pointer"
          >
            Search Laptops
          </button>
        </form>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="text-slate-400 font-semibold">Try:</span>
          {['MacBook', 'ThinkPad', 'XPS', 'Zenbook', 'Yoga'].map((ex) => (
            <button
              key={ex}
              type="button"
              onClick={() => {
                setSearchInput(ex);
                setQuery(ex);
                setPage(1);
                const next = new URLSearchParams(searchParams); next.set('q', ex); setSearchParams(next);
              }}
              className="px-2.5 py-1 rounded-lg bg-slate-100 hover:bg-indigo-50 hover:text-indigo-700 text-slate-600 font-medium transition cursor-pointer"
            >
              {ex}
            </button>
          ))}
        </div>

        {syncNotice && (
          <div className="p-3 rounded-xl bg-indigo-50 border border-indigo-200 text-xs font-semibold text-indigo-800">
            {syncNotice}
          </div>
        )}
      </div>

      {recOpen && (
        <div className="bg-white rounded-3xl border border-indigo-200 p-5 sm:p-6 shadow-xs space-y-4">
          <div>
            <h2 className="text-base font-black text-slate-900">Laptop Recommendation Finder</h2>
            <p className="text-xs text-slate-500">
              Recommendations are computed strictly from available catalogue specifications and verified retailer offers.
            </p>
          </div>
          <form onSubmit={handleFetchRecommendations} className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3 items-end">
            <div>
              <label className="text-[11px] font-bold text-slate-500 block mb-1">Max Budget (₹)</label>
              <input
                type="number"
                value={recCriteria.maxBudget}
                onChange={(e) => setRecCriteria((p) => ({ ...p, maxBudget: e.target.value }))}
                placeholder="e.g. 100000"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 text-xs font-mono"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold text-slate-500 block mb-1">Min RAM (GB)</label>
              <input
                type="number"
                value={recCriteria.minRamGb}
                onChange={(e) => setRecCriteria((p) => ({ ...p, minRamGb: e.target.value }))}
                placeholder="e.g. 16"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 text-xs font-mono"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold text-slate-500 block mb-1">Min Storage (GB)</label>
              <input
                type="number"
                value={recCriteria.minStorageGb}
                onChange={(e) => setRecCriteria((p) => ({ ...p, minStorageGb: e.target.value }))}
                placeholder="e.g. 512"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 text-xs font-mono"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold text-slate-500 block mb-1">Max Weight (kg)</label>
              <input
                type="number"
                step="0.1"
                value={recCriteria.maxWeightKg}
                onChange={(e) => setRecCriteria((p) => ({ ...p, maxWeightKg: e.target.value }))}
                placeholder="e.g. 1.5"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 text-xs font-mono"
              />
            </div>
            <label className="flex items-center gap-2 text-xs font-semibold text-slate-700 py-2 cursor-pointer">
              <input
                type="checkbox"
                checked={recCriteria.requireDedicatedGpu}
                onChange={(e) => setRecCriteria((p) => ({ ...p, requireDedicatedGpu: e.target.checked }))}
              />
              <span>Dedicated GPU</span>
            </label>
            <button
              type="submit"
              disabled={recLoading}
              className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold cursor-pointer"
            >
              {recLoading ? 'Finding...' : 'Get Matches'}
            </button>
          </form>

          {recommendations.length > 0 && (
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-2">
              {recommendations.map((rec) => (
                <div key={rec.id} className="p-4 rounded-2xl border border-indigo-100 bg-indigo-50/30 space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-bold text-sm text-slate-900 line-clamp-1">{rec.name}</span>
                    <span className="text-[11px] font-black text-indigo-700 bg-indigo-100 px-2 py-0.5 rounded-full">
                      Score {rec.recommendationScore}
                    </span>
                  </div>
                  <ul className="text-xs text-slate-600 space-y-1 list-disc list-inside">
                    {(rec.recommendationReasons || []).map((reason, idx) => (
                      <li key={idx}>{reason}</li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:hidden flex items-center justify-between">
          <button
            type="button"
            onClick={() => setMobileFiltersOpen((v) => !v)}
            className="px-4 py-2 rounded-xl bg-white border border-slate-200 text-xs font-bold text-slate-700 shadow-2xs"
          >
            {mobileFiltersOpen ? 'Hide Filters' : `Filters${activeFilterCount ? ` (${activeFilterCount})` : ''}`}
          </button>
          <select
            value={sortBy}
            onChange={(e) => { setSortBy(e.target.value); setPage(1); }}
            aria-label="Sort laptops"
            className="px-3 py-2 rounded-xl bg-white border border-slate-200 text-xs font-bold text-slate-700"
          >
            {SORT_OPTIONS.map((opt) => (
              <option key={opt.id} value={opt.id}>{opt.label}</option>
            ))}
          </select>
        </div>

        <aside className={`lg:col-span-3 bg-white rounded-3xl border border-slate-200 p-5 shadow-xs ${mobileFiltersOpen ? 'block' : 'hidden lg:block'}`}>
          <LaptopFilterPanel
            facets={facets}
            filters={filters}
            onChangeFilter={handleFilterChange}
            onSelectPriceRange={handleSelectPriceRange}
            onReset={handleResetFilters}
            activeFilterCount={activeFilterCount}
          />
        </aside>

        <section className="lg:col-span-9 space-y-4">
          <div className="bg-white rounded-2xl border border-slate-200 px-4 py-3 flex flex-wrap items-center justify-between gap-3">
            <div className="text-xs sm:text-sm font-semibold text-slate-600">
              {loading ? 'Searching laptops...' : `${totalItems} laptop(s) found`}
            </div>
            <div className="hidden lg:flex items-center gap-2">
              <span className="text-xs font-bold text-slate-500">Sort by:</span>
              <select
                value={sortBy}
                onChange={(e) => { setSortBy(e.target.value); setPage(1); }}
                aria-label="Sort laptops"
                className="px-3 py-1.5 rounded-xl bg-slate-50 border border-slate-200 text-xs font-bold text-slate-800 focus:outline-hidden focus:border-indigo-500"
              >
                {SORT_OPTIONS.map((opt) => (
                  <option key={opt.id} value={opt.id}>{opt.label}</option>
                ))}
              </select>
            </div>
          </div>

          {loading && <LoadingSkeleton count={6} />}
          {error && !loading && <ErrorState message={error} onRetry={fetchLaptops} />}

          {!loading && !error && items.length === 0 && (
            <EmptyState
              title="No laptops found"
              message={statusMessage || 'Try adjusting your search or filter criteria, or sync from the open Wikidata laptop catalogue.'}
              actionLabel={activeFilterCount > 0 ? 'Clear Filters' : 'Sync Wikidata Catalogue'}
              onAction={activeFilterCount > 0 ? handleResetFilters : handleSyncCatalogue}
            />
          )}

          {!loading && !error && items.length > 0 && (
            <>
              <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-5">
                {items.map((laptop) => (
                  <LaptopCard
                    key={laptop.id}
                    laptop={laptop}
                    isSelectedForCompare={selectedForCompare.some((p) => p.id === laptop.id)}
                    onToggleCompare={handleToggleCompare}
                    compareDisabled={selectedForCompare.length >= 4}
                  />
                ))}
              </div>

              {totalPages > 1 && (
                <div className="flex items-center justify-center gap-2 pt-4">
                  <button
                    type="button"
                    disabled={page <= 1}
                    onClick={() => setPage((p) => Math.max(1, p - 1))}
                    className="px-4 py-2 rounded-xl border border-slate-200 bg-white text-xs font-bold text-slate-700 disabled:opacity-40 cursor-pointer"
                  >
                    Previous
                  </button>
                  <span className="text-xs font-semibold text-slate-600 px-3">
                    Page {page} of {totalPages}
                  </span>
                  <button
                    type="button"
                    disabled={page >= totalPages}
                    onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
                    className="px-4 py-2 rounded-xl border border-slate-200 bg-white text-xs font-bold text-slate-700 disabled:opacity-40 cursor-pointer"
                  >
                    Next
                  </button>
                </div>
              )}
            </>
          )}

          {catalogueSources.length > 0 && (
            <div className="bg-slate-50 rounded-2xl border border-slate-200 p-4 text-xs text-slate-500 space-y-1">
              <div className="font-bold text-slate-700">Laptop Catalogue Data Sources</div>
              <div className="flex flex-wrap gap-3">
                {catalogueSources.map((src) => (
                  <span key={src.source} className="inline-flex items-center gap-1.5">
                    <span className={`w-2 h-2 rounded-full ${src.configured ? 'bg-emerald-500' : 'bg-amber-400'}`} />
                    <span className="font-semibold text-slate-700">{src.source}:</span>
                    <span>{src.configured ? src.license : `Requires ${src.requiredEnvVar || 'credentials'}`}</span>
                  </span>
                ))}
              </div>
            </div>
          )}
        </section>
      </div>

      {selectedForCompare.length > 0 && (
        <div className="fixed bottom-4 left-1/2 -translate-x-1/2 z-40 bg-slate-900 text-white px-5 py-3 rounded-2xl shadow-2xl border border-slate-700 flex flex-wrap items-center gap-4 max-w-[95vw]">
          <div className="text-xs font-semibold">
            <span className="font-black text-indigo-300">{selectedForCompare.length}/4</span> selected for comparison
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={selectedForCompare.length < 2}
              onClick={handleOpenCompare}
              className="px-4 py-1.5 rounded-xl bg-indigo-500 hover:bg-indigo-400 disabled:bg-slate-700 disabled:text-slate-400 text-xs font-bold transition cursor-pointer"
            >
              Compare Side-by-Side
            </button>
            <button
              type="button"
              onClick={() => setSelectedForCompare([])}
              className="px-3 py-1.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-xs font-semibold text-slate-300 cursor-pointer"
            >
              Clear
            </button>
          </div>
        </div>
      )}

      <LaptopComparisonModal
        isOpen={comparisonOpen}
        onClose={() => setComparisonOpen(false)}
        comparisonData={comparisonData}
        loading={comparisonLoading}
        error={comparisonError}
      />
    </div>
  );
};

export default LaptopsPage;
