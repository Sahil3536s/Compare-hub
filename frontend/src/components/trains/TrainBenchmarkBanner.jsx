import React, { useState } from 'react';

/**
 * TrainBenchmarkBanner
 *
 * Transparently communicates data provenance, benchmark methodology, and illustrative
 * schedule/fare estimates to the user.
 *
 * Features:
 * - Displays source type and provider name from backend DataSourceDto
 * - Explicitly communicates illustrative estimate nature (SCHEDULE_ESTIMATE)
 * - Prohibits misleading live-data claims when isLiveData is false
 * - Renders freshness info and disclaimer
 * - Handles missing or partial metadata gracefully with resilient defaults
 * - Collapsible details section for extended provenance information
 *
 * @param {Object} props
 * @param {Object} [props.dataSource] - Backend DataSourceDto object
 * @param {string} [props.className] - Additional Tailwind classes
 */
export const TrainBenchmarkBanner = ({ dataSource, className = '' }) => {
  const [isDetailsOpen, setIsDetailsOpen] = useState(false);

  // Normalize DataSourceDto fields with resilient fallbacks
  const sourceType = dataSource?.sourceType || 'SCHEDULE_BENCHMARK';
  const providerName = dataSource?.providerName || 'CompareHub Railway Benchmark Engine';
  const isLive = Boolean(dataSource?.isLiveData || dataSource?.liveData);
  const freshnessInfo =
    dataSource?.freshnessInfo ||
    'Offline benchmark timetable schedule and illustrative fare benchmarks modeled for common Indian Railways corridors';
  const disclaimer =
    dataSource?.disclaimer ||
    'Schedules, intermediate halts, and fares are illustrative benchmark estimates for planning and comparison. Seat availability reflects timetable estimates (SCHEDULE_ESTIMATE), not confirmed live IRCTC reservation status.';

  const formattedRetrievedAt = dataSource?.retrievedAt
    ? (() => {
        try {
          return new Date(dataSource.retrievedAt).toLocaleString(undefined, {
            dateStyle: 'medium',
            timeStyle: 'short',
          });
        } catch {
          return String(dataSource.retrievedAt);
        }
      })()
    : null;

  return (
    <div
      role="region"
      aria-label="Train Schedule Benchmark and Transparency Notice"
      className={`rounded-2xl border border-amber-200/80 bg-linear-to-r from-amber-50/90 via-amber-50/50 to-orange-50/40 p-4 text-amber-950 shadow-2xs transition-all ${className}`}
    >
      <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3">
        {/* Left Side: Icon and Notice Header */}
        <div className="flex items-start gap-3">
          <div className="w-8 h-8 rounded-xl bg-amber-100/90 border border-amber-200 flex items-center justify-center text-amber-700 shrink-0 text-base">
            ℹ️
          </div>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <span className="text-xs font-bold uppercase tracking-wider text-amber-900">
                {isLive ? 'Live Railway Data' : 'Benchmark Schedule & Fare Estimates'}
              </span>

              {/* Status Pill */}
              <span
                className={`px-2 py-0.5 rounded-full text-[10px] font-extrabold uppercase border ${
                  isLive
                    ? 'bg-emerald-100 text-emerald-800 border-emerald-200'
                    : 'bg-amber-100 text-amber-800 border-amber-200'
                }`}
              >
                {isLive ? 'Live IRCTC Sync' : 'Illustrative Estimate'}
              </span>

              <span className="text-[11px] text-amber-700/80 font-medium hidden md:inline">
                • {providerName}
              </span>
            </div>

            <p className="text-xs text-amber-800/90 mt-0.5 line-clamp-2 sm:line-clamp-1">
              {disclaimer}
            </p>
          </div>
        </div>

        {/* Right Side: Toggle Details Button */}
        <button
          type="button"
          onClick={() => setIsDetailsOpen((prev) => !prev)}
          className="text-xs font-semibold text-amber-800 hover:text-amber-950 bg-amber-100/60 hover:bg-amber-100 px-3 py-1.5 rounded-lg border border-amber-200/60 transition shrink-0 cursor-pointer flex items-center gap-1.5 self-end sm:self-auto"
          aria-expanded={isDetailsOpen}
        >
          <span>{isDetailsOpen ? 'Hide Details' : 'Data Details'}</span>
          <svg
            className={`w-3.5 h-3.5 transition-transform ${isDetailsOpen ? 'rotate-180' : ''}`}
            fill="none"
            stroke="currentColor"
            viewBox="0 0 24 24"
          >
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M19 9l-7 7-7-7" />
          </svg>
        </button>
      </div>

      {/* Expanded Provenance Details */}
      {isDetailsOpen && (
        <div className="mt-3.5 pt-3.5 border-t border-amber-200/60 grid grid-cols-1 sm:grid-cols-2 md:grid-cols-4 gap-3 text-xs">
          <div>
            <span className="text-[10px] uppercase font-bold text-amber-800/70 block">
              Data Source Type
            </span>
            <span className="font-semibold text-amber-900 font-mono text-[11px]">
              {sourceType}
            </span>
          </div>

          <div>
            <span className="text-[10px] uppercase font-bold text-amber-800/70 block">
              Benchmark Engine
            </span>
            <span className="font-semibold text-amber-900 truncate block">
              {providerName}
            </span>
          </div>

          <div>
            <span className="text-[10px] uppercase font-bold text-amber-800/70 block">
              Schedule Freshness
            </span>
            <span className="font-medium text-amber-900">
              {freshnessInfo}
            </span>
          </div>

          <div>
            <span className="text-[10px] uppercase font-bold text-amber-800/70 block">
              Last Retrieved
            </span>
            <span className="font-medium text-amber-900">
              {formattedRetrievedAt || 'Active Session Benchmark'}
            </span>
          </div>

          <div className="sm:col-span-2 md:col-span-4 mt-1 bg-amber-100/40 rounded-xl p-2.5 border border-amber-200/50">
            <p className="text-[11px] text-amber-800 leading-relaxed">
              <strong className="font-semibold">Notice regarding booking & seat availability:</strong> Fares, timings, and class allocations shown are benchmark models derived from baseline railway schedule databases. All class availability statuses (`SCHEDULE_ESTIMATE`) represent published timetable options and should be confirmed on the official IRCTC portal prior to booking.
            </p>
          </div>
        </div>
      )}
    </div>
  );
};

export default TrainBenchmarkBanner;
