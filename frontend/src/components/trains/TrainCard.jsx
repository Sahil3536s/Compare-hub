import React from 'react';

/**
 * Format minutes into readable hours and minutes.
 */
const formatDurationDisplay = (minutes, formattedDuration) => {
  if (formattedDuration) return formattedDuration;
  if (!minutes) return '--';
  const hrs = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return `${hrs}h ${mins > 0 ? `${mins}m` : ''}`.trim();
};

/**
 * Get readable train type label and styling.
 */
const getTrainTypeBadge = (trainType) => {
  const typeStr = String(trainType || '').toUpperCase();
  if (typeStr.includes('VANDE_BHARAT')) {
    return {
      name: 'Vande Bharat Express',
      bg: 'bg-indigo-600 text-white',
      border: 'border-indigo-600',
    };
  }
  if (typeStr.includes('RAJDHANI')) {
    return {
      name: 'Rajdhani Express',
      bg: 'bg-red-700 text-white',
      border: 'border-red-700',
    };
  }
  if (typeStr.includes('SHATABDI')) {
    return {
      name: 'Shatabdi Express',
      bg: 'bg-blue-700 text-white',
      border: 'border-blue-700',
    };
  }
  if (typeStr.includes('TEJAS')) {
    return {
      name: 'Tejas Express',
      bg: 'bg-amber-600 text-white',
      border: 'border-amber-600',
    };
  }
  if (typeStr.includes('DURONTO')) {
    return {
      name: 'Duronto Express',
      bg: 'bg-emerald-700 text-white',
      border: 'border-emerald-700',
    };
  }
  if (typeStr.includes('SUPERFAST')) {
    return {
      name: 'Superfast Express',
      bg: 'bg-slate-800 text-white',
      border: 'border-slate-800',
    };
  }
  return {
    name: typeStr.replace(/_/g, ' ') || 'Express',
    bg: 'bg-slate-700 text-white',
    border: 'border-slate-700',
  };
};

/**
 * TrainCard
 *
 * Renders an individual Smart Train search result with timing, duration, class-wise fares,
 * and benchmark estimate transparency.
 *
 * @param {Object} props
 * @param {Object} props.train - TrainSearchResultDto object
 * @param {Function} [props.onViewDetails] - Callback when "View Details" is clicked: (trainNumber) => void
 * @param {string} [props.selectedClass] - Active travel class filter code
 * @param {string} [props.className] - Additional Tailwind classes
 */
export const TrainCard = ({
  train = {},
  onViewDetails,
  selectedClass,
  className = '',
}) => {
  const {
    trainNumber = '',
    trainName = 'Train Service',
    trainType = 'EXPRESS',
    originStation = {},
    destinationStation = {},
    departureTime = '--:--',
    arrivalTime = '--:--',
    durationMinutes = 0,
    formattedDuration = '',
    distanceKm = null,
    runsOnDays = [],
    classes = [],
    cheapestFare = null,
    cheapestClass = '',
    isFastest = false,
    isCheapest = false,
    fastest = false,
    cheapest = false,
  } = train;

  const typeBadge = getTrainTypeBadge(trainType);
  const effectiveIsFastest = Boolean(isFastest || fastest);
  const effectiveIsCheapest = Boolean(isCheapest || cheapest);

  const ALL_DAYS = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];

  return (
    <div
      data-testid="train-card"
      className={`bg-white rounded-3xl border p-5 sm:p-6 transition-all duration-200 shadow-xs hover:shadow-md flex flex-col justify-between ${
        effectiveIsCheapest
          ? 'border-emerald-300 ring-2 ring-emerald-500/10'
          : effectiveIsFastest
          ? 'border-amber-300 ring-2 ring-amber-500/10'
          : 'border-slate-200/90 hover:border-slate-300'
      } ${className}`}
    >
      {/* Top Header: Train Info & Highlights */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
        <div className="flex items-center gap-3">
          {/* Train Icon Badge */}
          <div
            className={`w-11 h-11 rounded-2xl flex items-center justify-center font-black text-base shadow-xs shrink-0 select-none ${typeBadge.bg}`}
            title={typeBadge.name}
            aria-hidden="true"
          >
            🚆
          </div>

          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <h3 className="font-extrabold text-base text-slate-900 leading-tight">
                {trainName}
              </h3>
              {trainNumber && (
                <span className="text-xs font-mono font-bold px-2 py-0.5 rounded-md bg-slate-100 text-slate-700 border border-slate-200">
                  #{trainNumber}
                </span>
              )}
            </div>

            <div className="flex items-center gap-2 text-xs text-slate-500 mt-1 flex-wrap">
              <span className="font-semibold text-slate-700">{typeBadge.name}</span>
              {distanceKm && (
                <>
                  <span>•</span>
                  <span>{distanceKm.toLocaleString('en-IN')} km</span>
                </>
              )}
            </div>
          </div>
        </div>

        {/* Badges: Fastest / Cheapest Value */}
        <div className="flex items-center gap-1.5 flex-wrap">
          {effectiveIsCheapest && (
            <span className="px-2.5 py-1 rounded-xl text-xs font-extrabold bg-emerald-50 text-emerald-800 border border-emerald-200 shadow-2xs flex items-center gap-1">
              <span aria-hidden="true">🏷️</span> Cheapest Fare
            </span>
          )}
          {effectiveIsFastest && (
            <span className="px-2.5 py-1 rounded-xl text-xs font-extrabold bg-amber-50 text-amber-800 border border-amber-200 shadow-2xs flex items-center gap-1">
              <span aria-hidden="true">⚡</span> Fastest Train
            </span>
          )}
        </div>
      </div>

      {/* Middle Section: Route Timeline & Operating Days */}
      <div className="py-5 grid grid-cols-1 sm:grid-cols-3 items-center gap-4 text-center sm:text-left">
        {/* Origin */}
        <div>
          <div className="text-2xl font-black text-slate-900 font-mono tracking-tight">
            {departureTime}
          </div>
          <div className="text-xs font-bold text-slate-700 mt-1 flex items-center justify-center sm:justify-start gap-1.5">
            <span className="font-mono text-indigo-700 bg-indigo-50 px-1.5 py-0.5 rounded border border-indigo-100">
              {originStation.code || 'DEP'}
            </span>
            <span className="truncate max-w-[140px]" title={originStation.name}>
              {originStation.name || 'Origin'}
            </span>
          </div>
        </div>

        {/* Timeline Path & Duration */}
        <div className="flex flex-col items-center">
          <span className="text-xs font-bold text-slate-600 mb-1.5">
            {formatDurationDisplay(durationMinutes, formattedDuration)}
          </span>
          <div className="w-full max-w-[150px] flex items-center relative" aria-hidden="true">
            <div className="w-2.5 h-2.5 rounded-full border-2 border-indigo-600 bg-white" />
            <div className="flex-1 h-[2px] bg-indigo-200 relative">
              <div className="absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 text-xs">
                🚆
              </div>
            </div>
            <div className="w-2.5 h-2.5 rounded-full bg-indigo-600" />
          </div>

          {/* Operating Days */}
          {runsOnDays && runsOnDays.length > 0 && (
            <div className="flex items-center gap-1 mt-2.5 select-none" title={`Runs on: ${runsOnDays.join(', ')}`}>
              {ALL_DAYS.map((day) => {
                const operates = runsOnDays.includes(day);
                return (
                  <span
                    key={day}
                    className={`w-4 h-4 rounded text-[9px] font-bold flex items-center justify-center ${
                      operates
                        ? 'bg-indigo-100 text-indigo-800 font-extrabold'
                        : 'bg-slate-100 text-slate-300'
                    }`}
                  >
                    {day[0]}
                  </span>
                );
              })}
            </div>
          )}
        </div>

        {/* Destination */}
        <div className="sm:text-right">
          <div className="text-2xl font-black text-slate-900 font-mono tracking-tight">
            {arrivalTime}
          </div>
          <div className="text-xs font-bold text-slate-700 mt-1 flex items-center justify-center sm:justify-end gap-1.5">
            <span className="font-mono text-indigo-700 bg-indigo-50 px-1.5 py-0.5 rounded border border-indigo-100">
              {destinationStation.code || 'ARR'}
            </span>
            <span className="truncate max-w-[140px]" title={destinationStation.name}>
              {destinationStation.name || 'Destination'}
            </span>
          </div>
        </div>
      </div>

      {/* Class-wise Indicative Fares Row */}
      {classes && classes.length > 0 && (
        <div className="bg-slate-50/80 rounded-2xl p-3 border border-slate-200/70 mb-4">
          <div className="flex items-center justify-between text-[11px] font-bold text-slate-500 mb-2 select-none">
            <span>Indicative Class Fares</span>
            <span className="text-[10px] text-amber-700 font-medium">
              * Illustrative benchmark estimate
            </span>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
            {classes.map((cls, idx) => {
              const isClassSelected = selectedClass && cls.classCode === selectedClass;
              return (
                <div
                  key={`${cls.classCode || idx}`}
                  className={`p-2 rounded-xl border flex flex-col justify-between transition ${
                    isClassSelected
                      ? 'bg-indigo-50 border-indigo-300 ring-1 ring-indigo-400/30'
                      : 'bg-white border-slate-200/90'
                  }`}
                >
                  <div className="flex items-center justify-between gap-1">
                    <span className="font-black text-xs font-mono text-slate-900">
                      {cls.classCode}
                    </span>
                    {cls.cateringIncluded && (
                      <span className="text-[10px]" title="Catering / Meals Included" aria-label="Catering Included">
                        🍽️
                      </span>
                    )}
                  </div>

                  <div className="mt-1 flex items-baseline justify-between gap-1">
                    <span className="font-extrabold text-sm text-slate-900">
                      {cls.baseFare !== null && cls.baseFare !== undefined
                        ? `₹${Number(cls.baseFare).toLocaleString('en-IN')}`
                        : '--'}
                    </span>
                    <span className="text-[9px] font-semibold text-slate-400 uppercase">
                      {cls.availabilityStatus === 'SCHEDULE_ESTIMATE'
                        ? 'Est.'
                        : cls.availabilityStatus || 'Est.'}
                    </span>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Footer: Starting Fare & View Details Action */}
      <div className="pt-4 border-t border-slate-100 flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
        <div>
          <span className="text-[11px] text-slate-500 font-semibold block">
            Starting from
          </span>
          <div className="flex items-baseline gap-1.5">
            <span className="text-xl sm:text-2xl font-black text-slate-900">
              {cheapestFare !== null && cheapestFare !== undefined
                ? `₹${Number(cheapestFare).toLocaleString('en-IN')}`
                : '--'}
            </span>
            {cheapestClass && (
              <span className="text-xs font-bold text-slate-500">
                ({cheapestClass})
              </span>
            )}
          </div>
        </div>

        <button
          type="button"
          onClick={() => onViewDetails && onViewDetails(trainNumber)}
          className="inline-flex items-center justify-center gap-1.5 px-5 py-2.5 bg-slate-900 hover:bg-slate-800 text-white font-bold text-xs sm:text-sm rounded-xl transition cursor-pointer select-none"
        >
          <span>Route & Schedule</span>
          <span aria-hidden="true">→</span>
        </button>
      </div>
    </div>
  );
};

export default TrainCard;
