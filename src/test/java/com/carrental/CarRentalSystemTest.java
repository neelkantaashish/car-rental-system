package com.carrental;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarRentalSystemTest {
    private static final Instant PICKUP = Instant.parse("2027-01-12T10:30:00Z");

    @ParameterizedTest
    @EnumSource(CarType.class)
    void booksEachCarTypeForTheRequestedStartAndDuration(CarType type) {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(type, 1));

        Reservation booking = rentals.reserve(type, PICKUP, 3).orElseThrow();

        assertEquals(type, booking.type());
        assertEquals(PICKUP, booking.start());
        assertEquals(PICKUP.plus(3, ChronoUnit.DAYS), booking.end());
    }

    @Test
    void enforcesCapacitySeparatelyForEachType() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.SEDAN, 2, CarType.SUV, 1));

        assertTrue(rentals.reserve(CarType.SEDAN, PICKUP, 2).isPresent());
        assertTrue(rentals.reserve(CarType.SEDAN, PICKUP, 2).isPresent());
        assertTrue(rentals.reserve(CarType.SEDAN, PICKUP, 1).isEmpty());
        assertTrue(rentals.reserve(CarType.SUV, PICKUP, 1).isPresent());
        assertTrue(rentals.reserve(CarType.VAN, PICKUP, 1).isEmpty());
    }

    @Test
    void allowsPickupAtThePreviousReturnTime() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));
        Reservation booking = rentals.reserve(CarType.VAN, PICKUP, 1).orElseThrow();

        assertTrue(rentals.reserve(CarType.VAN, booking.end().minusNanos(1), 1).isEmpty());
        assertTrue(rentals.reserve(CarType.VAN, booking.end(), 1).isPresent());
    }

    @Test
    void usesPeakOccupancyAcrossTheWholeInterval() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.SUV, 2));
        Instant tomorrow = PICKUP.plus(1, ChronoUnit.DAYS);
        rentals.reserve(CarType.SUV, PICKUP, 1).orElseThrow();
        rentals.reserve(CarType.SUV, tomorrow, 1).orElseThrow();

        assertTrue(rentals.reserve(CarType.SUV, PICKUP, 2).isPresent());
        assertTrue(rentals.reserve(CarType.SUV, PICKUP.minus(1, ChronoUnit.DAYS), 3).isEmpty());
    }

    @Test
    void combinesMultiplePickupsAndReturnsAtTheSameInstant() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.SUV, 3));
        Instant handoff = PICKUP.plus(1, ChronoUnit.DAYS);
        for (int i = 0; i < 2; i++) {
            rentals.reserve(CarType.SUV, PICKUP, 1).orElseThrow();
            rentals.reserve(CarType.SUV, handoff, 1).orElseThrow();
        }

        assertTrue(rentals.reserve(CarType.SUV, PICKUP, 2).isPresent());
        assertTrue(rentals.reserve(CarType.SUV, handoff, 1).isEmpty());
    }

    @Test
    void rejectsBookingsForATypeWithExplicitlyZeroStock() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 0));

        assertTrue(rentals.reserve(CarType.VAN, PICKUP, 1).isEmpty());
    }

    @Test
    void rejectsMissingCarTypeOrPickupTime() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));

        assertThrows(NullPointerException.class, () -> rentals.reserve(null, PICKUP, 1));
        assertThrows(NullPointerException.class, () -> rentals.reserve(CarType.VAN, null, 1));
        assertTrue(rentals.reserve(CarType.VAN, PICKUP, 1).isPresent());
    }

    @Test
    void rejectsARentalWhoseReturnExceedsTheSupportedRange() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));
        Instant pickup = Instant.MAX.minus(1, ChronoUnit.DAYS);

        assertThrows(DateTimeException.class, () -> rentals.reserve(CarType.VAN, pickup, 2));
        assertEquals(Instant.MAX, rentals.reserve(CarType.VAN, pickup, 1).orElseThrow().end());
    }

    @ParameterizedTest
    @CsvSource({
            "2027-03-27T10:30+01:00[Europe/Warsaw], 2027-03-28T11:30+02:00[Europe/Warsaw]",
            "2027-10-30T10:30+02:00[Europe/Warsaw], 2027-10-31T09:30+01:00[Europe/Warsaw]"
    })
    void rentalDayRemains24HoursAcrossDaylightSavingChanges(String start, String expectedEnd) {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));
        Instant pickup = ZonedDateTime.parse(start).toInstant();

        Reservation booking = rentals.reserve(CarType.VAN, pickup, 1).orElseThrow();

        assertEquals(ZonedDateTime.parse(expectedEnd), booking.end().atZone(ZoneId.of("Europe/Warsaw")));
    }

    @Test
    void allowsPastPickupsInTheSimulation() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));

        assertEquals(Instant.EPOCH, rentals.reserve(CarType.VAN, Instant.EPOCH, 1).orElseThrow().start());
    }

    @Test
    void identicalRequestsCreateSeparateReservationsWhileStockLasts() {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 2));

        Reservation first = rentals.reserve(CarType.VAN, PICKUP, 1).orElseThrow();
        Reservation second = rentals.reserve(CarType.VAN, PICKUP, 1).orElseThrow();

        assertNotEquals(first.id(), second.id());
        assertTrue(rentals.reserve(CarType.VAN, PICKUP, 1).isEmpty());
    }

    @Test
    void rejectsInvalidCapacityAndDuration() {
        assertThrows(IllegalArgumentException.class, () -> new CarRentalSystem(Map.of(CarType.VAN, -1)));
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.VAN, 1));

        assertThrows(IllegalArgumentException.class, () -> rentals.reserve(CarType.VAN, PICKUP, 0));
        assertThrows(IllegalArgumentException.class, () -> rentals.reserve(CarType.VAN, PICKUP, -1));
        assertTrue(rentals.reserve(CarType.VAN, PICKUP, 1).isPresent());
    }

    @Test
    void acceptsExactlyOneOfTwoConcurrentRequestsForTheLastCar() throws Exception {
        CarRentalSystem rentals = new CarRentalSystem(Map.of(CarType.SEDAN, 1));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> reserveAfter(ready, start, rentals));
            var second = executor.submit(() -> reserveAfter(ready, start, rentals));
            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS), "Both booking workers should be ready");
            } finally {
                start.countDown();
            }

            int successes = (first.get(5, TimeUnit.SECONDS).isPresent() ? 1 : 0)
                    + (second.get(5, TimeUnit.SECONDS).isPresent() ? 1 : 0);
            assertEquals(1, successes);
        }
    }

    private static Optional<Reservation> reserveAfter(
            CountDownLatch ready, CountDownLatch start, CarRentalSystem rentals) throws InterruptedException {
        ready.countDown();
        start.await();
        return rentals.reserve(CarType.SEDAN, PICKUP, 1);
    }
}
