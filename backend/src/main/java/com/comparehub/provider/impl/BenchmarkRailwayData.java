package com.comparehub.provider.impl;

import com.comparehub.dto.TrainClassFareDto;
import com.comparehub.dto.TrainScheduleStopDto;
import com.comparehub.dto.TrainStationDto;
import com.comparehub.model.RailwayClass;
import com.comparehub.model.TrainType;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Isolated benchmark dataset for development, testing, and offline demonstrations.
 * Contains illustrative timetable benchmarks for Indian Railways major routes.
 * <p>
 * DISCLAIMER: This data is for estimation and benchmarking only. It does NOT represent
 * live railway or IRCTC data, nor does it guarantee actual seat availability or booking.
 */
public final class BenchmarkRailwayData {

    public static final String BENCHMARK_DISCLAIMER =
            "Schedules and fares are illustrative estimates based on standard benchmark timetables. " +
            "This is NOT live railway or IRCTC data. Seat availability is an estimate (SCHEDULE_ESTIMATE) " +
            "and does not provide live booking or seat reservation confirmation.";

    public static final String SCHEDULE_ESTIMATE_STATUS = "SCHEDULE_ESTIMATE";

    public record BenchmarkTrainRecord(
            String trainNumber,
            String trainName,
            TrainType trainType,
            String originStationCode,
            String destinationStationCode,
            LocalTime departureTime,
            LocalTime arrivalTime,
            int durationMinutes,
            String formattedDuration,
            int distanceKm,
            Set<String> runsOnDays,
            List<TrainClassFareDto> classes,
            List<TrainScheduleStopDto> stops,
            boolean pantryCarAvailable,
            boolean cateringAvailable
    ) {
        public boolean runsOnDay(String dayOfWeekAbbrev) {
            return runsOnDays != null && runsOnDays.contains(dayOfWeekAbbrev);
        }
    }

    private static final Map<String, TrainStationDto> STATIONS = new LinkedHashMap<>();
    private static final List<BenchmarkTrainRecord> TRAINS;

    static {
        // Sample Stations
        registerStation(TrainStationDto.builder()
                .code("NDLS").name("New Delhi").cityName("Delhi").state("Delhi").zone("NR")
                .latitude(28.6427).longitude(77.2215).displayName("New Delhi (NDLS)").build());

        registerStation(TrainStationDto.builder()
                .code("MMCT").name("Mumbai Central").cityName("Mumbai").state("Maharashtra").zone("WR")
                .latitude(18.9696).longitude(72.8194).displayName("Mumbai Central (MMCT)").build());

        registerStation(TrainStationDto.builder()
                .code("CSMT").name("Chhatrapati Shivaji Maharaj Terminus").cityName("Mumbai").state("Maharashtra").zone("CR")
                .latitude(18.9400).longitude(72.8353).displayName("Mumbai CSMT (CSMT)").build());

        registerStation(TrainStationDto.builder()
                .code("HWH").name("Howrah Junction").cityName("Kolkata").state("West Bengal").zone("ER")
                .latitude(22.5839).longitude(88.3426).displayName("Howrah Junction (HWH)").build());

        registerStation(TrainStationDto.builder()
                .code("SBC").name("KSR Bengaluru City").cityName("Bengaluru").state("Karnataka").zone("SWR")
                .latitude(12.9784).longitude(77.5695).displayName("KSR Bengaluru (SBC)").build());

        registerStation(TrainStationDto.builder()
                .code("MAS").name("MGR Chennai Central").cityName("Chennai").state("Tamil Nadu").zone("SR")
                .latitude(13.0827).longitude(80.2707).displayName("Chennai Central (MAS)").build());

        registerStation(TrainStationDto.builder()
                .code("ADI").name("Ahmedabad Junction").cityName("Ahmedabad").state("Gujarat").zone("WR")
                .latitude(23.0225).longitude(72.6029).displayName("Ahmedabad Junction (ADI)").build());

        registerStation(TrainStationDto.builder()
                .code("PNBE").name("Patna Junction").cityName("Patna").state("Bihar").zone("ECR")
                .latitude(25.6022).longitude(85.1376).displayName("Patna Junction (PNBE)").build());

        registerStation(TrainStationDto.builder()
                .code("BPL").name("Bhopal Junction").cityName("Bhopal").state("Madhya Pradesh").zone("WCR")
                .latitude(23.2678).longitude(77.4126).displayName("Bhopal Junction (BPL)").build());

        registerStation(TrainStationDto.builder()
                .code("CNB").name("Kanpur Central").cityName("Kanpur").state("Uttar Pradesh").zone("NCR")
                .latitude(26.4547).longitude(80.3507).displayName("Kanpur Central (CNB)").build());

        // Daily set
        Set<String> daily = Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

        TRAINS = List.of(
                // 1. NDLS -> MMCT: Tejas Rajdhani Express (Fastest on NDLS-MMCT)
                new BenchmarkTrainRecord(
                        "12952",
                        "New Delhi - Mumbai Central Tejas Rajdhani Express",
                        TrainType.RAJDHANI,
                        "NDLS", "MMCT",
                        LocalTime.of(16, 55), LocalTime.of(8, 35),
                        940, "15h 40m", 1386,
                        daily,
                        List.of(
                                buildFare(RailwayClass.FIRST_AC, new BigDecimal("4750.00"), true),
                                buildFare(RailwayClass.SECOND_AC, new BigDecimal("2890.00"), true),
                                buildFare(RailwayClass.THIRD_AC, new BigDecimal("2090.00"), true)
                        ),
                        List.of(
                                buildStop(1, "NDLS", "New Delhi", null, LocalTime.of(16, 55), 0, 0, 1),
                                buildStop(2, "KOTA", "Kota Junction", LocalTime.of(21, 30), LocalTime.of(21, 40), 10, 465, 1),
                                buildStop(3, "BRC", "Vadodara Junction", LocalTime.of(3, 50), LocalTime.of(4, 0), 10, 993, 2),
                                buildStop(4, "MMCT", "Mumbai Central", LocalTime.of(8, 35), null, 0, 1386, 2)
                        ),
                        true, true
                ),

                // 2. NDLS -> MMCT: August Kranti Tejas Rajdhani Express (Alternative train on route, has 3E)
                new BenchmarkTrainRecord(
                        "12954",
                        "August Kranti Tejas Rajdhani Express",
                        TrainType.RAJDHANI,
                        "NDLS", "MMCT",
                        LocalTime.of(17, 15), LocalTime.of(10, 5),
                        1010, "16h 50m", 1377,
                        daily,
                        List.of(
                                buildFare(RailwayClass.FIRST_AC, new BigDecimal("4650.00"), true),
                                buildFare(RailwayClass.SECOND_AC, new BigDecimal("2820.00"), true),
                                buildFare(RailwayClass.THIRD_AC, new BigDecimal("2040.00"), true),
                                buildFare(RailwayClass.THIRD_AC_ECONOMY, new BigDecimal("1920.00"), true)
                        ),
                        List.of(
                                buildStop(1, "NDLS", "New Delhi", null, LocalTime.of(17, 15), 0, 0, 1),
                                buildStop(2, "KOTA", "Kota Junction", LocalTime.of(22, 0), LocalTime.of(22, 10), 10, 465, 1),
                                buildStop(3, "BRC", "Vadodara Junction", LocalTime.of(4, 30), LocalTime.of(4, 40), 10, 993, 2),
                                buildStop(4, "MMCT", "Mumbai Central", LocalTime.of(10, 5), null, 0, 1377, 2)
                        ),
                        true, true
                ),

                // 3. MMCT -> NDLS: Return Tejas Rajdhani Express
                new BenchmarkTrainRecord(
                        "12951",
                        "Mumbai Central - New Delhi Tejas Rajdhani Express",
                        TrainType.RAJDHANI,
                        "MMCT", "NDLS",
                        LocalTime.of(17, 0), LocalTime.of(8, 32),
                        932, "15h 32m", 1386,
                        daily,
                        List.of(
                                buildFare(RailwayClass.FIRST_AC, new BigDecimal("4750.00"), true),
                                buildFare(RailwayClass.SECOND_AC, new BigDecimal("2890.00"), true),
                                buildFare(RailwayClass.THIRD_AC, new BigDecimal("2090.00"), true)
                        ),
                        List.of(
                                buildStop(1, "MMCT", "Mumbai Central", null, LocalTime.of(17, 0), 0, 0, 1),
                                buildStop(2, "BRC", "Vadodara Junction", LocalTime.of(21, 15), LocalTime.of(21, 25), 10, 393, 1),
                                buildStop(3, "KOTA", "Kota Junction", LocalTime.of(3, 15), LocalTime.of(3, 25), 10, 921, 2),
                                buildStop(4, "NDLS", "New Delhi", LocalTime.of(8, 32), null, 0, 1386, 2)
                        ),
                        true, true
                ),

                // 4. MMCT -> ADI: Vande Bharat Express (Runs MON-SAT, excludes SUN)
                new BenchmarkTrainRecord(
                        "20901",
                        "Mumbai Central - Gandhinagar Capital Vande Bharat Express",
                        TrainType.VANDE_BHARAT,
                        "MMCT", "ADI",
                        LocalTime.of(6, 0), LocalTime.of(11, 25),
                        325, "5h 25m", 491,
                        Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT"),
                        List.of(
                                buildFare(RailwayClass.EXECUTIVE_CHAIR_CAR, new BigDecimal("2460.00"), true),
                                buildFare(RailwayClass.AC_CHAIR_CAR, new BigDecimal("1255.00"), true)
                        ),
                        List.of(
                                buildStop(1, "MMCT", "Mumbai Central", null, LocalTime.of(6, 0), 0, 0, 1),
                                buildStop(2, "ST", "Surat", LocalTime.of(8, 30), LocalTime.of(8, 33), 3, 263, 1),
                                buildStop(3, "BRC", "Vadodara Junction", LocalTime.of(9, 56), LocalTime.of(9, 59), 3, 392, 1),
                                buildStop(4, "ADI", "Ahmedabad Junction", LocalTime.of(11, 25), null, 0, 491, 1)
                        ),
                        true, true
                ),

                // 5. ADI -> MMCT: Return Vande Bharat Express (Runs MON-SAT, excludes SUN)
                new BenchmarkTrainRecord(
                        "20902",
                        "Gandhinagar Capital - Mumbai Central Vande Bharat Express",
                        TrainType.VANDE_BHARAT,
                        "ADI", "MMCT",
                        LocalTime.of(15, 0), LocalTime.of(20, 25),
                        325, "5h 25m", 491,
                        Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT"),
                        List.of(
                                buildFare(RailwayClass.EXECUTIVE_CHAIR_CAR, new BigDecimal("2460.00"), true),
                                buildFare(RailwayClass.AC_CHAIR_CAR, new BigDecimal("1255.00"), true)
                        ),
                        List.of(
                                buildStop(1, "ADI", "Ahmedabad Junction", null, LocalTime.of(15, 0), 0, 0, 1),
                                buildStop(2, "BRC", "Vadodara Junction", LocalTime.of(16, 13), LocalTime.of(16, 16), 3, 99, 1),
                                buildStop(3, "ST", "Surat", LocalTime.of(17, 43), LocalTime.of(17, 46), 3, 228, 1),
                                buildStop(4, "MMCT", "Mumbai Central", LocalTime.of(20, 25), null, 0, 491, 1)
                        ),
                        true, true
                ),

                // 6. NDLS -> HWH: Howrah Rajdhani Express (Runs 6 days, excludes FRI)
                new BenchmarkTrainRecord(
                        "12302",
                        "New Delhi - Howrah Rajdhani Express",
                        TrainType.RAJDHANI,
                        "NDLS", "HWH",
                        LocalTime.of(16, 50), LocalTime.of(9, 55),
                        1025, "17h 05m", 1451,
                        Set.of("MON", "TUE", "WED", "THU", "SAT", "SUN"),
                        List.of(
                                buildFare(RailwayClass.FIRST_AC, new BigDecimal("4895.00"), true),
                                buildFare(RailwayClass.SECOND_AC, new BigDecimal("2975.00"), true),
                                buildFare(RailwayClass.THIRD_AC, new BigDecimal("2150.00"), true)
                        ),
                        List.of(
                                buildStop(1, "NDLS", "New Delhi", null, LocalTime.of(16, 50), 0, 0, 1),
                                buildStop(2, "CNB", "Kanpur Central", LocalTime.of(21, 32), LocalTime.of(21, 37), 5, 440, 1),
                                buildStop(3, "HWH", "Howrah Junction", LocalTime.of(9, 55), null, 0, 1451, 2)
                        ),
                        true, true
                ),

                // 7. MAS -> SBC: Shatabdi Express (Runs 6 days, excludes TUE)
                new BenchmarkTrainRecord(
                        "12007",
                        "MGR Chennai Central - KSR Bengaluru Shatabdi Express",
                        TrainType.SHATABDI,
                        "MAS", "SBC",
                        LocalTime.of(6, 0), LocalTime.of(11, 0),
                        300, "5h 00m", 359,
                        Set.of("MON", "WED", "THU", "FRI", "SAT", "SUN"),
                        List.of(
                                buildFare(RailwayClass.EXECUTIVE_CHAIR_CAR, new BigDecimal("1870.00"), true),
                                buildFare(RailwayClass.AC_CHAIR_CAR, new BigDecimal("980.00"), true)
                        ),
                        List.of(
                                buildStop(1, "MAS", "Chennai Central", null, LocalTime.of(6, 0), 0, 0, 1),
                                buildStop(2, "KJM", "Krishnarajapuram", LocalTime.of(10, 20), LocalTime.of(10, 22), 2, 345, 1),
                                buildStop(3, "SBC", "KSR Bengaluru", LocalTime.of(11, 0), null, 0, 359, 1)
                        ),
                        true, true
                ),

                // 8. MAS -> SBC: Vande Bharat Express (Runs 6 days, excludes WED - faster alternative)
                new BenchmarkTrainRecord(
                        "20607",
                        "MGR Chennai Central - Mysuru Vande Bharat Express",
                        TrainType.VANDE_BHARAT,
                        "MAS", "SBC",
                        LocalTime.of(5, 50), LocalTime.of(10, 20),
                        270, "4h 30m", 359,
                        Set.of("MON", "TUE", "THU", "FRI", "SAT", "SUN"),
                        List.of(
                                buildFare(RailwayClass.EXECUTIVE_CHAIR_CAR, new BigDecimal("1910.00"), true),
                                buildFare(RailwayClass.AC_CHAIR_CAR, new BigDecimal("1020.00"), true)
                        ),
                        List.of(
                                buildStop(1, "MAS", "Chennai Central", null, LocalTime.of(5, 50), 0, 0, 1),
                                buildStop(2, "KJM", "Krishnarajapuram", LocalTime.of(9, 48), LocalTime.of(9, 50), 2, 345, 1),
                                buildStop(3, "SBC", "KSR Bengaluru", LocalTime.of(10, 20), null, 0, 359, 1)
                        ),
                        true, true
                ),

                // 9. NDLS -> BPL: New Delhi - Bhopal Shatabdi Express (Daily)
                new BenchmarkTrainRecord(
                        "12002",
                        "New Delhi - Rani Kamlapati (Bhopal) Shatabdi Express",
                        TrainType.SHATABDI,
                        "NDLS", "BPL",
                        LocalTime.of(6, 0), LocalTime.of(14, 40),
                        520, "8h 40m", 707,
                        daily,
                        List.of(
                                buildFare(RailwayClass.EXECUTIVE_CHAIR_CAR, new BigDecimal("2585.00"), true),
                                buildFare(RailwayClass.AC_CHAIR_CAR, new BigDecimal("1485.00"), true)
                        ),
                        List.of(
                                buildStop(1, "NDLS", "New Delhi", null, LocalTime.of(6, 0), 0, 0, 1),
                                buildStop(2, "AGC", "Agra Cantt", LocalTime.of(7, 50), LocalTime.of(7, 55), 5, 195, 1),
                                buildStop(3, "GWL", "Gwalior Junction", LocalTime.of(9, 23), LocalTime.of(9, 28), 5, 313, 1),
                                buildStop(4, "BPL", "Bhopal Junction", LocalTime.of(14, 40), null, 0, 707, 1)
                        ),
                        true, true
                ),

                // 10. NDLS -> CSMT: Punjab Mail (Superfast, economical with Sleeper & 2S)
                new BenchmarkTrainRecord(
                        "12138",
                        "Punjab Mail",
                        TrainType.SUPERFAST,
                        "NDLS", "CSMT",
                        LocalTime.of(5, 15), LocalTime.of(7, 35),
                        1580, "26h 20m", 1541,
                        daily,
                        List.of(
                                buildFare(RailwayClass.FIRST_AC, new BigDecimal("3890.00"), false),
                                buildFare(RailwayClass.SECOND_AC, new BigDecimal("2290.00"), false),
                                buildFare(RailwayClass.THIRD_AC, new BigDecimal("1600.00"), false),
                                buildFare(RailwayClass.SLEEPER, new BigDecimal("605.00"), false),
                                buildFare(RailwayClass.SECOND_SITTING, new BigDecimal("370.00"), false)
                        ),
                        List.of(
                                buildStop(1, "NDLS", "New Delhi", null, LocalTime.of(5, 15), 0, 0, 1),
                                buildStop(2, "AGC", "Agra Cantt", LocalTime.of(8, 0), LocalTime.of(8, 5), 5, 195, 1),
                                buildStop(3, "CSMT", "Mumbai CSMT", LocalTime.of(7, 35), null, 0, 1541, 2)
                        ),
                        true, true
                )
        );
    }

    private BenchmarkRailwayData() {
        // Utility class
    }

    private static void registerStation(TrainStationDto station) {
        STATIONS.put(station.getCode().toUpperCase(), station);
    }

    private static TrainClassFareDto buildFare(RailwayClass rc, BigDecimal fare, boolean catering) {
        return TrainClassFareDto.builder()
                .railwayClass(rc)
                .classCode(rc.getCode())
                .className(rc.getDisplayName())
                .baseFare(fare)
                .cateringIncluded(catering)
                .availabilityStatus(SCHEDULE_ESTIMATE_STATUS)
                .quota("GN")
                .build();
    }

    private static TrainScheduleStopDto buildStop(int seq, String code, String name,
                                                  LocalTime arr, LocalTime dep,
                                                  int halt, int dist, int day) {
        return TrainScheduleStopDto.builder()
                .stopSequence(seq)
                .stationCode(code)
                .stationName(name)
                .arrivalTime(arr)
                .departureTime(dep)
                .haltMinutes(halt)
                .distanceFromOriginKm(dist)
                .dayCount(day)
                .build();
    }

    public static Map<String, TrainStationDto> getStations() {
        return Collections.unmodifiableMap(STATIONS);
    }

    public static TrainStationDto getStation(String code) {
        if (code == null) {
            return null;
        }
        return STATIONS.get(code.trim().toUpperCase());
    }

    public static List<BenchmarkTrainRecord> getTrains() {
        return Collections.unmodifiableList(TRAINS);
    }
}
