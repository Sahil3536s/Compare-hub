import React, { useState, useEffect, useRef, useCallback, useId } from 'react';
import { searchStations } from '../../services/trainService';

/**
 * Reusable StationAutocomplete component for Smart Train.
 *
 * Features:
 * - Debounced input search (~300ms) with minimum 2 characters trigger
 * - Outdated response race-condition prevention via activeRequestId
 * - Request cancellation via AbortController
 * - Full keyboard navigation (ArrowDown, ArrowUp, Enter, Escape)
 * - Click selection and click-outside dismissal
 * - Clear button
 * - Complete TrainStationDto object emitted through onChange (not just string)
 * - Accessible ARIA attributes and focus states
 * - Displays station name, station code, city, and state
 */
export const StationAutocomplete = ({
  id,
  label,
  selectedStation = null,
  value,
  onChange,
  onSelect,
  placeholder = 'Search station name or code (e.g. NDLS, Mumbai)...',
  disabled = false,
  required = false,
  icon = '🚆',
  className = '',
  'aria-label': ariaLabel,
}) => {
  const generatedId = useId();
  const inputId = id || `station-autocomplete-${generatedId}`;
  const listboxId = `${inputId}-listbox`;

  // Compute initial display text from selectedStation or value
  const getInitialDisplay = () => {
    if (selectedStation && typeof selectedStation === 'object') {
      return selectedStation.displayName || `${selectedStation.code} - ${selectedStation.name}`;
    }
    if (value && typeof value === 'object') {
      return value.displayName || `${value.code} - ${value.name}`;
    }
    if (typeof value === 'string') {
      return value;
    }
    return '';
  };

  const [inputValue, setInputValue] = useState(getInitialDisplay);
  const [suggestions, setSuggestions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [isOpen, setIsOpen] = useState(false);
  const [highlightedIndex, setHighlightedIndex] = useState(-1);
  const [hasSearched, setHasSearched] = useState(false);
  const [searchError, setSearchError] = useState(null);

  const containerRef = useRef(null);
  const inputRef = useRef(null);
  const activeRequestId = useRef(0);
  const debounceTimerRef = useRef(null);
  const abortControllerRef = useRef(null);
  const isSelectedRef = useRef(false);

  // Synchronize internal text state when parent selectedStation or value changes
  useEffect(() => {
    if (selectedStation && typeof selectedStation === 'object') {
      const labelText = selectedStation.displayName || `${selectedStation.code} - ${selectedStation.name}`;
      setInputValue(labelText);
      isSelectedRef.current = true;
    } else if (value && typeof value === 'object') {
      const labelText = value.displayName || `${value.code} - ${value.name}`;
      setInputValue(labelText);
      isSelectedRef.current = true;
    } else if (typeof value === 'string') {
      setInputValue(value);
    } else if (!selectedStation && !value && isSelectedRef.current) {
      setInputValue('');
      isSelectedRef.current = false;
    }
  }, [selectedStation, value]);

  // Cleanup pending timer and in-flight request on unmount
  useEffect(() => {
    return () => {
      if (debounceTimerRef.current) {
        clearTimeout(debounceTimerRef.current);
      }
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, []);

  // Click-outside listener to dismiss dropdown
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (containerRef.current && !containerRef.current.contains(event.target)) {
        setIsOpen(false);
        setHighlightedIndex(-1);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('touchstart', handleClickOutside);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('touchstart', handleClickOutside);
    };
  }, []);

  // Fetch suggestions with AbortController and request ID guard
  const fetchSuggestions = useCallback(async (queryText) => {
    const trimmed = queryText.trim();
    if (trimmed.length < 2) {
      setSuggestions([]);
      setLoading(false);
      setIsOpen(false);
      setHasSearched(false);
      setSearchError(null);
      return;
    }

    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    abortControllerRef.current = new AbortController();
    const { signal } = abortControllerRef.current;

    const currentReq = ++activeRequestId.current;
    setLoading(true);
    setSearchError(null);

    try {
      const stations = await searchStations(trimmed, signal);
      if (currentReq === activeRequestId.current) {
        setSuggestions(stations || []);
        setHasSearched(true);
        setIsOpen(true);
        setHighlightedIndex(-1);
      }
    } catch (err) {
      // Don't report aborted request as an error
      if (err.name === 'AbortError' || err.name === 'CanceledError') {
        return;
      }
      if (currentReq === activeRequestId.current) {
        console.warn('Station search error:', err.message || err);
        setSearchError('Station suggestions temporarily unavailable. You can enter station code directly.');
        setSuggestions([]);
        setHasSearched(true);
        setIsOpen(true);
      }
    } finally {
      if (currentReq === activeRequestId.current) {
        setLoading(false);
      }
    }
  }, []);

  // Input change with 300ms debounce
  const handleInputChange = (e) => {
    const val = e.target.value;
    isSelectedRef.current = false;
    setInputValue(val);

    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }

    if (val.trim().length >= 2) {
      setLoading(true);
      debounceTimerRef.current = setTimeout(() => {
        fetchSuggestions(val);
      }, 300);
    } else {
      setSuggestions([]);
      setIsOpen(false);
      setLoading(false);
      setHasSearched(false);
      setSearchError(null);
      // Notify parent of cleared selection if user backspaced to empty
      if (val.trim() === '' && onChange) {
        onChange(null);
      }
    }
  };

  // Select suggestion handler
  const handleSelectSuggestion = (station) => {
    isSelectedRef.current = true;
    const displayLabel = station.displayName || `${station.code} - ${station.name}`;
    setInputValue(displayLabel);
    setIsOpen(false);
    setSuggestions([]);
    setHighlightedIndex(-1);
    setSearchError(null);

    if (onChange) {
      onChange(station);
    }
    if (onSelect) {
      onSelect(station);
    }
  };

  // Clear input and selection
  const handleClear = () => {
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    setInputValue('');
    setSuggestions([]);
    setIsOpen(false);
    setHighlightedIndex(-1);
    setHasSearched(false);
    setSearchError(null);
    isSelectedRef.current = false;

    if (onChange) {
      onChange(null);
    }
    if (inputRef.current) {
      inputRef.current.focus();
    }
  };

  // Keyboard navigation
  const handleKeyDown = (e) => {
    if (!isOpen && (e.key === 'ArrowDown' || e.key === 'ArrowUp')) {
      if (suggestions.length > 0) {
        setIsOpen(true);
        return;
      }
    }

    if (e.key === 'ArrowDown') {
      e.preventDefault();
      if (suggestions.length > 0) {
        setHighlightedIndex((prev) => (prev + 1) % suggestions.length);
      }
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      if (suggestions.length > 0) {
        setHighlightedIndex((prev) => (prev - 1 + suggestions.length) % suggestions.length);
      }
    } else if (e.key === 'Enter') {
      if (isOpen && highlightedIndex >= 0 && highlightedIndex < suggestions.length) {
        e.preventDefault();
        handleSelectSuggestion(suggestions[highlightedIndex]);
      }
    } else if (e.key === 'Escape') {
      setIsOpen(false);
      setHighlightedIndex(-1);
    }
  };

  const activeDescendantId = highlightedIndex >= 0 ? `${inputId}-opt-${highlightedIndex}` : undefined;

  return (
    <div ref={containerRef} className={`relative flex flex-col gap-1.5 ${className}`}>
      {label && (
        <label htmlFor={inputId} className="text-xs font-semibold text-slate-700 select-none">
          {label}
        </label>
      )}

      <div className="relative">
        {/* Leading Icon */}
        <span
          className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-base select-none"
          aria-hidden="true"
        >
          {icon}
        </span>

        {/* Input */}
        <input
          ref={inputRef}
          id={inputId}
          type="text"
          role="combobox"
          aria-expanded={isOpen}
          aria-autocomplete="list"
          aria-controls={listboxId}
          aria-activedescendant={activeDescendantId}
          aria-label={ariaLabel || label || 'Search railway station'}
          required={required}
          disabled={disabled}
          value={inputValue}
          onChange={handleInputChange}
          onFocus={() => {
            if (suggestions.length > 0) setIsOpen(true);
          }}
          onKeyDown={handleKeyDown}
          placeholder={placeholder}
          autoComplete="off"
          className="w-full pl-9 pr-9 py-2.5 bg-slate-50 border border-slate-200 rounded-xl text-sm font-semibold text-slate-900 placeholder:text-slate-400 placeholder:font-normal focus:outline-hidden focus:border-indigo-500 focus:bg-white transition"
        />

        {/* Trailing Spinner or Clear Button */}
        <div className="absolute inset-y-0 right-0 pr-3 flex items-center gap-1.5">
          {loading && (
            <div
              role="status"
              aria-label="Searching stations"
              data-testid="station-autocomplete-loading"
              className="w-4 h-4 border-2 border-indigo-600 border-t-transparent rounded-full animate-spin"
            />
          )}

          {inputValue && !disabled && (
            <button
              type="button"
              onClick={handleClear}
              aria-label="Clear station selection"
              className="w-5 h-5 rounded-full hover:bg-slate-200 text-slate-400 hover:text-slate-600 flex items-center justify-center text-xs font-bold transition cursor-pointer"
            >
              ✕
            </button>
          )}
        </div>
      </div>

      {/* Dropdown Suggestions Listbox */}
      {isOpen && (
        <div
          id={listboxId}
          role="listbox"
          aria-label="Station suggestions"
          className="absolute left-0 right-0 top-full mt-1 bg-white rounded-2xl border border-slate-200 shadow-xl z-50 overflow-hidden divide-y divide-slate-100 max-h-72 overflow-y-auto"
        >
          {loading && suggestions.length === 0 && (
            <div className="p-3.5 text-center text-xs text-slate-500 flex items-center justify-center gap-2">
              <div className="w-3.5 h-3.5 border-2 border-indigo-500 border-t-transparent rounded-full animate-spin" />
              <span>Searching railway stations...</span>
            </div>
          )}

          {searchError && (
            <div className="p-3 text-xs text-amber-700 bg-amber-50 font-medium">
              {searchError}
            </div>
          )}

          {!loading && !searchError && hasSearched && suggestions.length === 0 && (
            <div className="p-4 text-center text-xs text-slate-500 font-medium">
              No matching stations found for &quot;<span className="font-semibold text-slate-800">{inputValue}</span>&quot;
            </div>
          )}

          {suggestions.map((station, idx) => {
            const isHighlighted = idx === highlightedIndex;
            const optionId = `${inputId}-opt-${idx}`;
            const locationInfo = [station.cityName, station.state].filter(Boolean).join(', ');

            return (
              <div
                key={`${station.code}-${idx}`}
                id={optionId}
                role="option"
                aria-selected={isHighlighted}
                onMouseEnter={() => setHighlightedIndex(idx)}
                onClick={() => handleSelectSuggestion(station)}
                className={`w-full p-3 text-left flex items-start gap-2.5 transition cursor-pointer select-none ${
                  isHighlighted ? 'bg-indigo-50/80 text-indigo-950' : 'hover:bg-slate-50 text-slate-800'
                }`}
              >
                {/* Station Code Badge */}
                <div className="w-12 h-9 rounded-xl flex items-center justify-center font-mono font-black text-xs shrink-0 bg-indigo-50 border border-indigo-200/60 text-indigo-700">
                  {station.code}
                </div>

                {/* Station Details */}
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-1.5 flex-wrap">
                    <p className="text-xs font-bold text-slate-900 truncate">
                      {station.name}
                    </p>
                    {station.zone && (
                      <span className="px-1.5 py-0.5 rounded text-[9px] font-extrabold uppercase bg-slate-100 text-slate-600 border border-slate-200">
                        {station.zone} Zone
                      </span>
                    )}
                  </div>
                  {locationInfo && (
                    <p className="text-[11px] text-slate-500 truncate mt-0.5">
                      {locationInfo}
                    </p>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export default StationAutocomplete;
