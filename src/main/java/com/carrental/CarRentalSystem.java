package com.carrental;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

public final class CarRentalSystem {
    private final Map<CarType, Integer> capacity;
    private final Map<CarType, List<Reservation>> reservations = new EnumMap<>(CarType.class);

    public CarRentalSystem(Map<CarType, Integer> capacity) {
        this.capacity = Map.copyOf(capacity);
        if (this.capacity.values().stream().anyMatch(count -> count < 0)) {
            throw new IllegalArgumentException("Fleet capacity cannot be negative");
        }
        for (CarType type : CarType.values()) {
            reservations.put(type, new ArrayList<>());
        }
    }

    /**
     * Books one car from the pickup instant (inclusive) to the return instant (exclusive).
     * Each rental day is exactly 24 elapsed hours.
     *
     * @param type the requested car type
     * @param start the pickup instant
     * @param days the number of rental days
     * @return the confirmed reservation, or empty if the type has no available capacity
     *         for the full interval
     * @throws NullPointerException if the car type or pickup instant is null
     * @throws IllegalArgumentException if the number of days is less than one
     * @throws java.time.DateTimeException if the return instant is outside the supported range
     */
    public synchronized Optional<Reservation> reserve(CarType type, Instant start, int days) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(start, "start");
        if (days <= 0) {
            throw new IllegalArgumentException("Rental duration must be at least one day");
        }
        Instant end = start.plus(days, ChronoUnit.DAYS);
        int stock = capacity.getOrDefault(type, 0);
        List<Reservation> bookings = reservations.get(type);
        if (stock == 0 || isFullyBooked(bookings, stock, start, end)) {
            return Optional.empty();
        }

        Reservation reservation = new Reservation(UUID.randomUUID(), type, start, end);
        bookings.add(reservation);
        return Optional.of(reservation);
    }

    private static boolean isFullyBooked(List<Reservation> bookings, int stock, Instant start, Instant end) {
        var occupancyChanges = new TreeMap<Instant, Integer>();
        for (Reservation booking : bookings) {
            if (!booking.start().isBefore(end) || !booking.end().isAfter(start)) {
                continue;
            }

            Instant overlapStart = booking.start().isAfter(start) ? booking.start() : start;
            Instant overlapEnd = booking.end().isBefore(end) ? booking.end() : end;
            occupancyChanges.merge(overlapStart, 1, Integer::sum);
            occupancyChanges.merge(overlapEnd, -1, Integer::sum);
        }

        // Combining pickups and returns at the same instant permits back-to-back rentals.
        int occupied = 0;
        for (int change : occupancyChanges.values()) {
            occupied += change;
            if (occupied >= stock) {
                return true;
            }
        }
        return false;
    }
}
