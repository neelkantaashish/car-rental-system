# car-rental-system

A small Java simulation for booking sedans, SUVs, and vans from a limited fleet.

## Run the tests

Use JDK 25 and Maven. In IntelliJ IDEA, open `pom.xml` as a Maven project and select JDK 25 for the project SDK and Maven runner. On the command line, point `JAVA_HOME` to JDK 25 and confirm that `mvn -version` reports Java 25.

```sh
mvn test
```

## Book a car

```java
var rentals = new CarRentalSystem(Map.of(CarType.SEDAN, 2, CarType.SUV, 1, CarType.VAN, 1));
var pickup = Instant.parse("2027-01-12T10:30:00Z");
var booking = rentals.reserve(CarType.SEDAN, pickup, 3);
```

A successful booking returns an immutable reservation with an ID, car type, pickup, and return. A sold-out request returns `Optional.empty()`. Omitted car types have zero stock. The service rejects negative fleet counts and durations shorter than one day.

## Booking rules and tradeoffs

- Each rental day is exactly 24 hours. The caller converts any local pickup time to an `Instant` before booking. A rental occupies the interval from pickup inclusive to return exclusive, so a car can go out again at its return time.
- Bookings reserve capacity by type. The service sweeps the pickups and returns of overlapping reservations to find peak occupancy within the requested interval. Multiple reservations can overlap the request at different times and use the same unit of capacity.
- The capacity check and insertion share one lock, so simultaneous requests through the same service instance cannot overbook. That lock serializes bookings for all vehicle types.
- Each request scans bookings for the requested type and sorts the timestamps of overlapping pickups and returns. The simulation keeps all bookings in memory, starts empty on restart, and models neither individual vehicle assignment nor cancellation.
