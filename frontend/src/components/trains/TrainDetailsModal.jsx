import React, { useState, useEffect, useRef, useCallback } from 'react';
import { getTrainDetails } from '../../services/trainService';
import TrainBenchmarkBanner from './TrainBenchmarkBanner';

/**
 * TrainDetailsModal
 *
 * Displays detailed route timetable, halt stops, amenities, and benchmark
 * data provenance for a selected train.
 *
 * @param {Object} props
 * @param {boolean} props.isOpen - Whether the modal is visible
 * @param {string} props.trainNumber - 5-digit Indian Railways train number
 * @param {Function} props.onClose - Close modal callback
 */
export const TrainDetailsModal = ({
  isOpen = false,
  trainNumber = '',
  onClose,
}) => {
  const [details, setDetails] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  const abortControllerRef = useRef(null);

  const fetchDetails = useCallback(async (num) => {
    if (!num) return;

    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    abortControllerRef.current = new AbortController();

    setLoading(true);
    setError(null);

    try {
      const data = await getTrainDetails(num, abortControllerRef.current.signal);
      setDetails(data);
    } catch (err) {
      if (err.name === 'AbortError' || err.name === 'CanceledError') {
        return;
      }
      console.warn('Failed to load train details:', err.message || err);
      setError(err.message || 'Unable to retrieve train schedule. Please try again.');
    } finally {
      setLoading(false);
    }
  }, []);

  // Fetch when opened or trainNumber changes
  useEffect(() => {
    if (isOpen && trainNumber) {
      fetchDetails(trainNumber);
    } else {
      setDetails(null);
      setError(null);
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    }

    return () => {
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, [isOpen, trainNumber, fetchDetails]);

  // Handle Escape key to close
  useEffect(() => {
    if (!isOpen) return;

    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && onClose) {
        onClose();
      }
    };

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="train-details-modal-title"
      data-testid="train-details-modal"
      className="fixed inset-0 z-50 flex items-center justify-center p-3 sm:p-4 bg-slate-900/60 backdrop-blur-xs animate-fadeIn"
      onClick={(e) => {
        if (e.target === e.currentTarget && onClose) onClose();
      }}
    >
      <div className="bg-white rounded-3xl max-w-3xl w-full p-5 sm:p-7 shadow-2xl border border-slate-100 relative space-y-5 max-h-[90vh] overflow-y-auto min-w-0">
        {/* Close button */}
        <button
          type="button"
          onClick={onClose}
          aria-label="Close train details"
          className="absolute top-4 right-4 sm:top-5 sm:right-5 w-8 h-8 rounded-full bg-slate-100 hover:bg-slate-200 text-slate-500 hover:text-slate-800 flex items-center justify-center transition cursor-pointer"
        >
          ✕
        </button>

        {/* Loading State */}
        {loading && (
          <div className="py-16 text-center space-y-3" role="status">
            <div className="w-8 h-8 border-3 border-indigo-600 border-t-transparent rounded-full animate-spin mx-auto" />
            <p className="text-xs font-semibold text-slate-500">
              Loading timetable and halts for #{trainNumber}...
            </p>
          </div>
        )}

        {/* Error State with Retry */}
        {!loading && error && (
          <div className="py-12 text-center space-y-3">
            <div className="w-12 h-12 bg-rose-50 text-rose-600 rounded-2xl flex items-center justify-center mx-auto text-xl">
              ⚠️
            </div>
            <h3 className="text-base font-bold text-slate-900">
              Unable to load schedule
            </h3>
            <p className="text-xs text-slate-500 max-w-sm mx-auto">{error}</p>
            <button
              type="button"
              onClick={() => fetchDetails(trainNumber)}
              className="px-4 py-2 bg-slate-900 hover:bg-slate-800 text-white rounded-xl text-xs font-bold transition cursor-pointer"
            >
              Try Again
            </button>
          </div>
        )}

        {/* Details Content */}
        {!loading && !error && details && (
          <>
            {/* Header: Train info and summary stats */}
            <div className="border-b border-slate-100 pb-4 pr-8">
              <div className="flex items-center gap-2 mb-1.5 flex-wrap">
                <span className="text-[10px] font-bold uppercase tracking-wider bg-indigo-50 text-indigo-700 px-2 py-0.5 rounded-md border border-indigo-100">
                  {details.trainType || 'Express'}
                </span>
                <span className="text-xs font-mono font-bold text-slate-600">
                  #{details.trainNumber}
                </span>
              </div>

              <h2
                id="train-details-modal-title"
                className="text-lg sm:text-2xl font-black text-slate-900 leading-tight"
              >
                {details.trainName}
              </h2>

              <div className="flex items-center gap-4 text-xs font-semibold text-slate-600 mt-2 flex-wrap">
                <span>
                  {details.originStation?.code || 'DEP'} → {details.destinationStation?.code || 'ARR'}
                </span>
                {details.formattedDuration && (
                  <>
                    <span>•</span>
                    <span>{details.formattedDuration}</span>
                  </>
                )}
                {details.distanceKm && (
                  <>
                    <span>•</span>
                    <span>{details.distanceKm.toLocaleString('en-IN')} km</span>
                  </>
                )}
              </div>
            </div>

            {/* Benchmark Transparency Notice */}
            <TrainBenchmarkBanner dataSource={details.dataSource} />

            {/* Amenities and Offered Classes */}
            <div className="bg-slate-50 rounded-2xl p-4 border border-slate-200/80 space-y-3">
              <div className="text-xs font-bold uppercase tracking-wider text-slate-500 select-none">
                Onboard Amenities & Offered Classes
              </div>

              <div className="flex items-center gap-3 flex-wrap text-xs">
                {/* Pantry Car */}
                <span
                  className={`px-3 py-1.5 rounded-xl font-bold flex items-center gap-1.5 border ${
                    details.pantryCarAvailable
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : 'bg-slate-100 text-slate-500 border-slate-200'
                  }`}
                >
                  <span>{details.pantryCarAvailable ? '🍽️' : '🚫'}</span>
                  <span>{details.pantryCarAvailable ? 'Pantry Car Available' : 'No Pantry Car'}</span>
                </span>

                {/* Catering */}
                <span
                  className={`px-3 py-1.5 rounded-xl font-bold flex items-center gap-1.5 border ${
                    details.cateringAvailable
                      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
                      : 'bg-slate-100 text-slate-500 border-slate-200'
                  }`}
                >
                  <span>{details.cateringAvailable ? '☕' : '🚫'}</span>
                  <span>{details.cateringAvailable ? 'Onboard Catering' : 'No Catering'}</span>
                </span>
              </div>

              {/* Classes Offered Pills */}
              {details.classesOffered && details.classesOffered.length > 0 && (
                <div className="pt-2 border-t border-slate-200/60 flex items-center gap-1.5 flex-wrap">
                  <span className="text-[11px] font-semibold text-slate-500 mr-1 select-none">
                    Classes:
                  </span>
                  {details.classesOffered.map((cls) => {
                    const code = typeof cls === 'string' ? cls : cls.code || cls.name || 'CLASS';
                    return (
                      <span
                        key={code}
                        className="px-2 py-0.5 rounded-md bg-white border border-slate-200 text-xs font-mono font-bold text-slate-800"
                      >
                        {code}
                      </span>
                    );
                  })}
                </div>
              )}
            </div>

            {/* Timetable Stops Table */}
            <div>
              <div className="flex items-center justify-between mb-2">
                <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 select-none">
                  Route Timetable & Halts
                </h3>
                {details.stops && (
                  <span className="text-[11px] text-slate-400 font-semibold">
                    {details.stops.length} stations
                  </span>
                )}
              </div>

              <div className="border border-slate-200 rounded-2xl overflow-hidden shadow-2xs">
                <div className="max-h-72 overflow-y-auto">
                  <table className="w-full text-left border-collapse text-xs">
                    <thead className="bg-slate-100 text-slate-600 font-bold uppercase tracking-wider text-[10px] sticky top-0 z-10 select-none">
                      <tr>
                        <th className="p-2.5 pl-3">#</th>
                        <th className="p-2.5">Station</th>
                        <th className="p-2.5">Arr</th>
                        <th className="p-2.5">Dep</th>
                        <th className="p-2.5">Halt</th>
                        <th className="p-2.5 text-right pr-3">Distance</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 bg-white">
                      {details.stops && details.stops.length > 0 ? (
                        details.stops.map((stop, idx) => (
                          <tr
                            key={`${stop.stationCode || idx}-${stop.stopSequence}`}
                            className="hover:bg-slate-50/80 transition"
                          >
                            <td className="p-2.5 pl-3 font-mono text-slate-400 font-bold">
                              {stop.stopSequence || idx + 1}
                            </td>
                            <td className="p-2.5 font-semibold text-slate-900">
                              <div className="flex items-center gap-1.5 flex-wrap">
                                <span>{stop.stationName}</span>
                                <span className="font-mono text-[10px] text-indigo-700 bg-indigo-50 px-1 rounded">
                                  {stop.stationCode}
                                </span>
                              </div>
                            </td>
                            <td className="p-2.5 font-mono text-slate-600">
                              {stop.arrivalTime || 'Origin'}
                            </td>
                            <td className="p-2.5 font-mono text-slate-900 font-bold">
                              {stop.departureTime || 'Terminus'}
                            </td>
                            <td className="p-2.5 text-slate-600">
                              {stop.haltMinutes > 0 ? `${stop.haltMinutes}m` : '--'}
                            </td>
                            <td className="p-2.5 text-right pr-3 font-mono text-slate-500">
                              {stop.distanceFromOriginKm !== undefined
                                ? `${stop.distanceFromOriginKm} km`
                                : '--'}
                            </td>
                          </tr>
                        ))
                      ) : (
                        <tr>
                          <td colSpan="6" className="p-4 text-center text-slate-400">
                            No stop schedule available.
                          </td>
                        </tr>
                      )}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>

            {/* Bottom Modal Close Button */}
            <div className="pt-2 flex justify-end">
              <button
                type="button"
                onClick={onClose}
                className="px-5 py-2.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 font-bold text-xs transition cursor-pointer"
              >
                Close Timetable
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
};

export default TrainDetailsModal;
