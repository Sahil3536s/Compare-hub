import React, { useState } from 'react';
import StationAutocomplete from './StationAutocomplete';

/**
 * Supported Indian Railways travel classes mapped to actual backend RailwayClass enum.
 */
export const RAILWAY_CLASSES = [
  { code: 'all', label: 'All Classes' },
  { code: '1A', label: '1A - AC First Class' },
  { code: '2A', label: '2A - AC 2 Tier' },
  { code: '3A', label: '3A - AC 3 Tier' },
  { code: '3E', label: '3E - AC 3 Economy' },
  { code: 'SL', label: 'SL - Sleeper Class' },
  { code: 'CC', label: 'CC - AC Chair Car' },
  { code: 'EC', label: 'EC - Executive Chair Car' },
  { code: '2S', label: '2S - Second Sitting' },
];

/**
 * TrainSearchForm
 *
 * Search criteria form for Smart Train journey comparison.
 *
 * @param {Object} props
 * @param {Function} props.onSearch - Callback invoked on valid submit: ({ from, to, date, travelClass, fromStation, toStation }) => void
 * @param {Object} [props.initialValues] - Optional initial values
 * @param {boolean} [props.isLoading=false] - Loading indicator for submission
 * @param {string} [props.className] - Additional Tailwind classes
 */
export const TrainSearchForm = ({
  onSearch,
  initialValues = {},
  isLoading = false,
  className = '',
}) => {
  // Today's date in YYYY-MM-DD
  const todayStr = new Date().toISOString().split('T')[0];

  // Default upcoming journey date (today + 7 days)
  const defaultJourneyDate = () => {
    const d = new Date();
    d.setDate(d.getDate() + 7);
    return d.toISOString().split('T')[0];
  };

  const [fromStation, setFromStation] = useState(initialValues.fromStation || null);
  const [toStation, setToStation] = useState(initialValues.toStation || null);
  const [journeyDate, setJourneyDate] = useState(initialValues.date || defaultJourneyDate());
  const [travelClass, setTravelClass] = useState(initialValues.travelClass || 'all');
  const [validationError, setValidationError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  // Station swap handler
  const handleSwapStations = () => {
    setValidationError('');
    const tempFrom = fromStation;
    setFromStation(toStation);
    setToStation(tempFrom);
  };

  // Validation
  const validateForm = () => {
    if (!fromStation || !fromStation.code) {
      return 'Please select a valid origin station.';
    }
    if (!toStation || !toStation.code) {
      return 'Please select a valid destination station.';
    }

    const originCode = fromStation.code.trim().toUpperCase();
    const destCode = toStation.code.trim().toUpperCase();

    if (originCode === destCode) {
      return 'Origin and destination stations cannot be identical.';
    }

    if (!journeyDate) {
      return 'Please select a journey date.';
    }

    if (journeyDate < todayStr) {
      return 'Journey date cannot be in the past.';
    }

    return null;
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    if (isLoading || isSubmitting) return;

    const error = validateForm();
    if (error) {
      setValidationError(error);
      return;
    }

    setValidationError('');
    setIsSubmitting(true);

    if (onSearch) {
      onSearch({
        from: fromStation.code.trim().toUpperCase(),
        to: toStation.code.trim().toUpperCase(),
        date: journeyDate,
        travelClass: travelClass && travelClass !== 'all' ? travelClass : undefined,
        fromStation,
        toStation,
      });
    }

    // Brief timeout to prevent accidental rapid double-submissions
    setTimeout(() => {
      setIsSubmitting(false);
    }, 400);
  };

  return (
    <form
      role="search"
      noValidate
      aria-label="Train search form"
      onSubmit={handleSubmit}
      className={`bg-white rounded-3xl border border-slate-200/90 shadow-sm p-4 sm:p-6 transition-all ${className}`}
    >
      {/* Validation Banner */}
      {validationError && (
        <div
          role="alert"
          aria-live="assertive"
          className="mb-4 p-3 bg-rose-50 border border-rose-200 rounded-xl text-rose-800 text-xs font-semibold flex items-center justify-between gap-2"
        >
          <div className="flex items-center gap-2">
            <span>⚠️</span>
            <span>{validationError}</span>
          </div>
          <button
            type="button"
            onClick={() => setValidationError('')}
            aria-label="Dismiss error"
            className="text-rose-500 hover:text-rose-700 text-sm font-bold cursor-pointer"
          >
            ✕
          </button>
        </div>
      )}

      {/* Main Grid: Origin, Swap, Destination, Date, Class, Search Button */}
      <div className="grid grid-cols-1 md:grid-cols-12 gap-3 items-end">
        {/* Origin Station */}
        <div className="md:col-span-4">
          <StationAutocomplete
            id="train-origin-station"
            label="From Station"
            placeholder="Origin station (e.g. NDLS)..."
            selectedStation={fromStation}
            onChange={(station) => {
              setFromStation(station);
              setValidationError('');
            }}
            icon="🚉"
            required
          />
        </div>

        {/* Swap Button (Desktop center, mobile inline) */}
        <div className="md:col-span-1 flex justify-center pb-0.5">
          <button
            type="button"
            onClick={handleSwapStations}
            aria-label="Swap origin and destination stations"
            title="Swap stations"
            className="w-10 h-10 rounded-xl bg-slate-100 hover:bg-indigo-50 hover:text-indigo-600 text-slate-500 border border-slate-200 flex items-center justify-center transition cursor-pointer select-none"
          >
            ⇄
          </button>
        </div>

        {/* Destination Station */}
        <div className="md:col-span-4">
          <StationAutocomplete
            id="train-destination-station"
            label="To Station"
            placeholder="Destination station (e.g. MMCT)..."
            selectedStation={toStation}
            onChange={(station) => {
              setToStation(station);
              setValidationError('');
            }}
            icon="🏁"
            required
          />
        </div>

        {/* Journey Date */}
        <div className="md:col-span-3 flex flex-col gap-1.5">
          <label htmlFor="train-journey-date" className="text-xs font-semibold text-slate-700 select-none">
            Journey Date
          </label>
          <input
            id="train-journey-date"
            type="date"
            min={todayStr}
            value={journeyDate}
            onChange={(e) => {
              setJourneyDate(e.target.value);
              setValidationError('');
            }}
            required
            className="w-full px-3 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm font-semibold text-slate-900 focus:outline-hidden focus:border-indigo-500 focus:bg-white transition"
          />
        </div>
      </div>

      {/* Bottom Row: Travel Class Filter & Submit Button */}
      <div className="mt-4 pt-4 border-t border-slate-100 flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
        {/* Class Selector */}
        <div className="flex items-center gap-2">
          <label htmlFor="train-travel-class" className="text-xs font-semibold text-slate-600 shrink-0 select-none">
            Class:
          </label>
          <select
            id="train-travel-class"
            value={travelClass}
            onChange={(e) => setTravelClass(e.target.value)}
            className="px-3 py-1.5 bg-slate-50 border border-slate-200 rounded-xl text-xs font-semibold text-slate-800 focus:outline-hidden focus:border-indigo-500 transition cursor-pointer"
          >
            {RAILWAY_CLASSES.map((rc) => (
              <option key={rc.code} value={rc.code}>
                {rc.label}
              </option>
            ))}
          </select>
        </div>

        {/* Search Submit Button */}
        <button
          type="submit"
          disabled={isLoading || isSubmitting}
          className="inline-flex items-center justify-center gap-2 px-6 py-2.5 bg-indigo-600 hover:bg-indigo-700 disabled:bg-indigo-300 text-white font-bold text-sm rounded-xl shadow-xs transition cursor-pointer disabled:cursor-not-allowed select-none"
        >
          {isLoading || isSubmitting ? (
            <>
              <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin" />
              <span>Searching...</span>
            </>
          ) : (
            <>
              <span>🔍</span>
              <span>Search Trains</span>
            </>
          )}
        </button>
      </div>
    </form>
  );
};

export default TrainSearchForm;
