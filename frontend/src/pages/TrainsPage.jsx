import React, { useState, useEffect, useRef, useCallback } from 'react';
import { searchTrains } from '../services/trainService';
import TrainSearchForm from '../components/trains/TrainSearchForm';
import TrainFilterPanel, { SORT_OPTIONS } from '../components/trains/TrainFilterPanel';
import TrainCard from '../components/trains/TrainCard';
import TrainCardSkeleton from '../components/trains/TrainCardSkeleton';
import TrainDetailsModal from '../components/trains/TrainDetailsModal';
import TrainBenchmarkBanner from '../components/trains/TrainBenchmarkBanner';
import EmptyState from '../components/EmptyState';
import ErrorState from '../components/ErrorState';

// Quick-select popular benchmark routes for easy testing & exploration
const POPULAR_TRAIN_ROUTES = [
  {
    from: { code: 'NDLS', name: 'New Delhi', cityName: 'Delhi', displayName: 'NDLS - New Delhi (Delhi)' },
    to: { code: 'MMCT', name: 'Mumbai Central', cityName: 'Mumbai', displayName: 'MMCT - Mumbai Central (Mumbai)' },
    label: 'Delhi → Mumbai',
  },
  {
    from: { code: 'NDLS', name: 'New Delhi', cityName: 'Delhi', displayName: 'NDLS - New Delhi (Delhi)' },
    to: { code: 'LKO', name: 'Lucknow Charbagh', cityName: 'Lucknow', displayName: 'LKO - Lucknow Charbagh (Lucknow)' },
    label: 'Delhi → Lucknow',
  },
  {
    from: { code: 'HWH', name: 'Howrah Junction', cityName: 'Kolkata', displayName: 'HWH - Howrah Junction (Kolkata)' },
    to: { code: 'NDLS', name: 'New Delhi', cityName: 'Delhi', displayName: 'NDLS - New Delhi (Delhi)' },
    label: 'Kolkata → Delhi',
  },
  {
    from: { code: 'NDLS', name: 'New Delhi', cityName: 'Delhi', displayName: 'NDLS - New Delhi (Delhi)' },
    to: { code: 'BSB', name: 'Varanasi Junction', cityName: 'Varanasi', displayName: 'BSB - Varanasi Junction (Varanasi)' },
    label: 'Delhi → Varanasi',
  },
];

export const TrainsPage = () => {
  // Page Lifecycle State: 'IDLE' | 'LOADING' | 'SUCCESS' | 'EMPTY' | 'ERROR'
  const [pageState, setPageState] = useState('IDLE');

  // Active search criteria
  const [searchParams, setSearchParams] = useState(null);

  // Active filter criteria
  const [filters, setFilters] = useState({
    sortBy: 'cheapest',
    trainType: 'all',
    maxPrice: null,
    maxDurationMinutes: null,
  });

  // Response results
  const [searchResults, setSearchResults] = useState(null);
  const [errorMessage, setErrorMessage] = useState('');

  // Selected train for details timetable modal
  const [selectedTrainNumber, setSelectedTrainNumber] = useState(null);
  const [isModalOpen, setIsModalOpen] = useState(false);

  // Mobile filter drawer toggle
  const [isMobileFilterOpen, setIsMobileFilterOpen] = useState(false);

  // Request cancellation ref
  const abortControllerRef = useRef(null);
  const activeSearchIdRef = useRef(0);

  // Cleanup pending request on unmount
  useEffect(() => {
    return () => {
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, []);

  // Execute train search via backend API
  const executeSearch = useCallback(
    async (paramsToSearch, activeFilters = filters) => {
      if (!paramsToSearch || !paramsToSearch.from || !paramsToSearch.to || !paramsToSearch.date) {
        return;
      }

      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
      abortControllerRef.current = new AbortController();
      const { signal } = abortControllerRef.current;

      const currentSearchId = ++activeSearchIdRef.current;
      setPageState('LOADING');
      setErrorMessage('');

      const apiPayload = {
        from: paramsToSearch.from,
        to: paramsToSearch.to,
        date: paramsToSearch.date,
        travelClass:
          paramsToSearch.travelClass && paramsToSearch.travelClass !== 'all'
            ? paramsToSearch.travelClass
            : undefined,
        trainType:
          activeFilters.trainType && activeFilters.trainType !== 'all'
            ? activeFilters.trainType
            : undefined,
        sortBy: activeFilters.sortBy || 'cheapest',
        maxPrice: activeFilters.maxPrice || undefined,
        maxDurationMinutes: activeFilters.maxDurationMinutes || undefined,
      };

      try {
        const response = await searchTrains(apiPayload, signal);

        if (currentSearchId === activeSearchIdRef.current) {
          setSearchResults(response);

          if (!response || !response.trains || response.trains.length === 0) {
            setPageState('EMPTY');
          } else {
            setPageState('SUCCESS');
          }
        }
      } catch (err) {
        if (err.name === 'AbortError' || err.name === 'CanceledError') {
          return;
        }

        if (currentSearchId === activeSearchIdRef.current) {
          console.warn('Smart Train search failed:', err.message || err);
          setErrorMessage(
            err.message || 'Unable to load train options for this route. Please check your criteria and retry.'
          );
          setPageState('ERROR');
        }
      }
    },
    [filters]
  );

  // Triggered when user submits TrainSearchForm
  const handleFormSearch = (formCriteria) => {
    setSearchParams(formCriteria);
    executeSearch(formCriteria, filters);
  };

  // Triggered when user adjusts filters in TrainFilterPanel
  const handleFilterChange = (newFilters) => {
    setFilters(newFilters);
    if (searchParams) {
      executeSearch(searchParams, newFilters);
    }
  };

  // Reset filters
  const handleResetFilters = () => {
    const defaultFilters = {
      sortBy: 'cheapest',
      trainType: 'all',
      maxPrice: null,
      maxDurationMinutes: null,
    };
    setFilters(defaultFilters);
    if (searchParams) {
      executeSearch(searchParams, defaultFilters);
    }
  };

  // Handle quick popular route click
  const handleQuickRoute = (route) => {
    const today = new Date();
    today.setDate(today.getDate() + 7);
    const dateStr = today.toISOString().split('T')[0];

    const criteria = {
      from: route.from.code,
      to: route.to.code,
      date: dateStr,
      travelClass: undefined,
      fromStation: route.from,
      toStation: route.to,
    };

    setSearchParams(criteria);
    executeSearch(criteria, filters);
  };

  // Open Details Modal
  const handleViewDetails = (trainNumber) => {
    setSelectedTrainNumber(trainNumber);
    setIsModalOpen(true);
  };

  // Retry on error
  const handleRetry = () => {
    if (searchParams) {
      executeSearch(searchParams, filters);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50/60 pb-16">
      {/* Top Hero Banner */}
      <div className="bg-slate-900 text-white pt-10 pb-16 px-4 sm:px-6 lg:px-8 border-b border-slate-800">
        <div className="max-w-7xl mx-auto space-y-3">
          <div className="flex items-center gap-2">
            <span className="px-2.5 py-1 rounded-full text-xs font-black uppercase tracking-wider bg-indigo-500/20 text-indigo-300 border border-indigo-400/30">
              Smart Train Search
            </span>
            <span className="text-xs text-slate-400 font-medium hidden sm:inline">
              CompareHub Railway Schedule Benchmark Engine
            </span>
          </div>

          <h1 className="text-2xl sm:text-4xl font-black tracking-tight">
            Compare Trains, Schedules & Indicative Fares
          </h1>

          <p className="text-slate-400 text-xs sm:text-sm max-w-2xl leading-relaxed">
            Search comprehensive timetables, route stops, and class-wise indicative benchmark fares across Indian Railways corridors.
          </p>
        </div>
      </div>

      {/* Main Container */}
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 -mt-8">
        {/* Search Form Card */}
        <div className="mb-6">
          <TrainSearchForm
            onSearch={handleFormSearch}
            initialValues={searchParams || {}}
            isLoading={pageState === 'LOADING'}
          />
        </div>

        {/* Global Benchmark Transparency Notice */}
        <div className="mb-6">
          <TrainBenchmarkBanner dataSource={searchResults?.dataSource} />
        </div>

        {/* Popular Quick Route Suggestion Chips (when IDLE) */}
        {pageState === 'IDLE' && (
          <div className="bg-white rounded-3xl border border-slate-200/90 p-6 shadow-xs space-y-4">
            <div className="flex items-center gap-2">
              <span className="text-base" aria-hidden="true">⚡</span>
              <h2 className="text-sm font-bold text-slate-800 uppercase tracking-wider">
                Popular Benchmark Corridors
              </h2>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-4 gap-3">
              {POPULAR_TRAIN_ROUTES.map((route) => (
                <button
                  key={route.label}
                  type="button"
                  onClick={() => handleQuickRoute(route)}
                  className="p-3.5 rounded-2xl bg-slate-50 hover:bg-indigo-50/70 border border-slate-200 hover:border-indigo-300 text-left transition group cursor-pointer"
                >
                  <div className="text-xs font-black text-slate-900 group-hover:text-indigo-900">
                    {route.label}
                  </div>
                  <div className="text-[11px] text-slate-500 mt-1 flex items-center gap-1 font-mono">
                    <span>{route.from.code}</span>
                    <span>→</span>
                    <span>{route.to.code}</span>
                  </div>
                </button>
              ))}
            </div>
          </div>
        )}

        {/* Results Area (Loading / Success / Empty / Error) */}
        {pageState !== 'IDLE' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
            {/* Desktop Left Sidebar: Filter Panel */}
            <div className="hidden lg:block lg:col-span-4 sticky top-24">
              <TrainFilterPanel
                sortBy={filters.sortBy}
                trainType={filters.trainType}
                maxPrice={filters.maxPrice}
                maxDurationMinutes={filters.maxDurationMinutes}
                onChange={handleFilterChange}
                onResetFilters={handleResetFilters}
              />
            </div>

            {/* Mobile Filter Button Bar */}
            <div className="lg:hidden flex items-center justify-between bg-white p-3.5 rounded-2xl border border-slate-200 shadow-2xs">
              <div className="text-xs font-bold text-slate-800">
                {searchResults?.totalTrainsFound
                  ? `${searchResults.totalTrainsFound} Trains Found`
                  : 'Filters & Sorting'}
              </div>

              <button
                type="button"
                onClick={() => setIsMobileFilterOpen(true)}
                className="px-3 py-1.5 bg-slate-900 text-white rounded-xl text-xs font-bold flex items-center gap-1.5 cursor-pointer"
              >
                <span>🎛️</span>
                <span>Filters</span>
              </button>
            </div>

            {/* Right Main Column: Summary + Cards */}
            <div className="lg:col-span-8 space-y-4">
              {/* Summary Bar (When SUCCESS) */}
              {pageState === 'SUCCESS' && searchResults && (
                <div className="bg-white rounded-2xl border border-slate-200/90 p-4 shadow-2xs flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="text-sm font-black text-slate-900 flex items-center gap-2">
                      <span>{searchResults.totalTrainsFound} Trains Available</span>
                      <span className="text-xs font-medium text-slate-400">
                        ({searchParams?.date})
                      </span>
                    </div>
                    <div className="text-xs text-slate-500 font-medium mt-0.5">
                      {searchResults.fromStation?.name} ({searchResults.fromStation?.code}) →{' '}
                      {searchResults.toStation?.name} ({searchResults.toStation?.code})
                    </div>
                  </div>

                  {/* Quick Highlight Metrics */}
                  <div className="flex items-center gap-3 text-xs">
                    {searchResults.cheapestPrice && (
                      <div className="bg-emerald-50 text-emerald-800 border border-emerald-200 px-2.5 py-1 rounded-xl font-bold">
                        Cheapest: ₹{Number(searchResults.cheapestPrice).toLocaleString('en-IN')}
                      </div>
                    )}
                    {searchResults.fastestDurationMinutes && (
                      <div className="bg-amber-50 text-amber-800 border border-amber-200 px-2.5 py-1 rounded-xl font-bold hidden sm:block">
                        Fastest: {Math.floor(searchResults.fastestDurationMinutes / 60)}h{' '}
                        {searchResults.fastestDurationMinutes % 60}m
                      </div>
                    )}
                  </div>
                </div>
              )}

              {/* State: LOADING */}
              {pageState === 'LOADING' && <TrainCardSkeleton count={3} />}

              {/* State: EMPTY */}
              {pageState === 'EMPTY' && (
                <EmptyState
                  title="No Trains Found"
                  description="We couldn't find any trains matching your search criteria and filters. Try adjusting your journey date, clearing category filters, or raising duration/fare limits."
                  actionLabel="Reset Filters"
                  onAction={handleResetFilters}
                />
              )}

              {/* State: ERROR */}
              {pageState === 'ERROR' && (
                <ErrorState
                  title="Unable to Search Trains"
                  message={errorMessage}
                  onRetry={handleRetry}
                />
              )}

              {/* State: SUCCESS (Results List) */}
              {pageState === 'SUCCESS' &&
                searchResults?.trains?.map((train) => (
                  <TrainCard
                    key={train.trainNumber}
                    train={train}
                    selectedClass={searchParams?.travelClass}
                    onViewDetails={handleViewDetails}
                  />
                ))}
            </div>
          </div>
        )}

        {/* Mobile Filter Drawer Overlay */}
        {isMobileFilterOpen && (
          <div
            className="fixed inset-0 z-50 bg-slate-900/60 backdrop-blur-xs lg:hidden flex justify-end animate-fadeIn"
            onClick={(e) => {
              if (e.target === e.currentTarget) setIsMobileFilterOpen(false);
            }}
          >
            <div className="w-full max-w-xs bg-white h-full shadow-2xl">
              <TrainFilterPanel
                sortBy={filters.sortBy}
                trainType={filters.trainType}
                maxPrice={filters.maxPrice}
                maxDurationMinutes={filters.maxDurationMinutes}
                onChange={(newF) => {
                  handleFilterChange(newF);
                }}
                onResetFilters={handleResetFilters}
                isMobileDrawer={true}
                onCloseDrawer={() => setIsMobileFilterOpen(false)}
              />
            </div>
          </div>
        )}

        {/* Train Details Timetable Modal */}
        <TrainDetailsModal
          isOpen={isModalOpen}
          trainNumber={selectedTrainNumber}
          onClose={() => {
            setIsModalOpen(false);
            setSelectedTrainNumber(null);
          }}
        />
      </div>
    </div>
  );
};

export default TrainsPage;
