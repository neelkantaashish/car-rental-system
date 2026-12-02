package com.carrental;

import java.time.Instant;
import java.util.UUID;

public record Reservation(UUID id, CarType type, Instant start, Instant end) {}
