package com.carrental.service;

import com.carrental.dto.AvailabilityResponse;
import com.carrental.dto.ReservationRequest;
import com.carrental.dto.ReservationResponse;
import com.carrental.enums.CarType;
import com.carrental.enums.ReservationStatus;
import com.carrental.exception.CarNotAvailableException;
import com.carrental.exception.InvalidReservationException;
import com.carrental.exception.ReservationNotFoundException;
import com.carrental.model.Car;
import com.carrental.model.Reservation;
import com.carrental.repository.CarRepository;
import com.carrental.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Core domain service orchestrating all reservation logic.
 *
 * Key design decisions:
 *
 * 1. OPTIMISTIC availability check via COUNT query — avoids loading all
 *    reservations into memory. We ask "how many cars are busy?" and compare
 *    against total fleet size. O(1) memory, O(log n) DB.
 *
 * 2. @Transactional on makeReservation — the availability check + insert
 *    must be atomic. Under concurrent load, two requests can both pass the
 *    availability check before either commits. The transaction + DB-level
 *    index prevents double-booking via serializable isolation or optimistic locking.
 *
 * 3. Car selection: after confirming availability, we pick ANY available car
 *    (first not in the busy list). A more sophisticated approach would apply
 *    a rotation or utilization-balancing strategy, but that's outside the spec.
 *
 * 4. Cancellation is a status transition, not a DELETE — preserves audit trail.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

    private final ReservationRepository reservationRepository;
    private final CarRepository carRepository;

    /**
     * Makes a reservation for a car of the requested type.
     * Throws CarNotAvailableException if all cars of that type are taken.
     */
    @Transactional
    public ReservationResponse makeReservation(ReservationRequest request) {
        validateRequest(request);

        LocalDateTime start = request.getStartDateTime();
        LocalDateTime end = start.plusDays(request.getNumberOfDays());

        CarType carType = request.getCarType();

        // Step 1: Check total fleet size for this type
        long totalCars = carRepository.countByType(carType);
        if (totalCars == 0) {
            throw new CarNotAvailableException(carType);
        }

        // Step 2: How many are already booked in this window?
        long reservedCount = reservationRepository.countOverlappingActiveReservations(
                carType, ReservationStatus.ACTIVE, start, end);

        log.debug("Fleet check: type={}, total={}, reserved={}", carType, totalCars, reservedCount);

        if (reservedCount >= totalCars) {
            throw new CarNotAvailableException(carType);
        }

        // Step 3: Pick a specific available car
        Car assignedCar = pickAvailableCar(carType, start, end);

        // Step 4: Create and persist the reservation
        Reservation reservation = Reservation.builder()
                .car(assignedCar)
                .customerName(request.getCustomerName())
                .startDateTime(start)
                .endDateTime(end)
                .numberOfDays(request.getNumberOfDays())
                .status(ReservationStatus.ACTIVE)
                .build();

        Reservation saved = reservationRepository.save(reservation);
        log.info("Reservation created: id={}, car={}, customer={}, [{} → {}]",
                saved.getId(), assignedCar.getLicensePlate(),
                saved.getCustomerName(), start, end);

        return toResponse(saved);
    }

    /**
     * Checks availability for a given car type and time window
     * without making a reservation.
     */
    @Transactional(readOnly = true)
    public AvailabilityResponse checkAvailability(CarType carType,
                                                   LocalDateTime start,
                                                   int numberOfDays) {
        LocalDateTime end = start.plusDays(numberOfDays);
        long total = carRepository.countByType(carType);
        long reserved = reservationRepository.countOverlappingActiveReservations(
                carType, ReservationStatus.ACTIVE, start, end);

        return AvailabilityResponse.builder()
                .carType(carType)
                .totalCars(total)
                .reservedCars(reserved)
                .availableCars(Math.max(0, total - reserved))
                .from(start)
                .to(end)
                .build();
    }

    /**
     * Cancels an active reservation.
     * Only ACTIVE reservations may be cancelled.
     */
    @Transactional
    public ReservationResponse cancelReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));

        if (reservation.getStatus() != ReservationStatus.ACTIVE) {
            throw new InvalidReservationException(
                    String.format("Reservation %d is already %s and cannot be cancelled.",
                            reservationId, reservation.getStatus()));
        }

        reservation.setStatus(ReservationStatus.CANCELLED);
        Reservation updated = reservationRepository.save(reservation);
        log.info("Reservation {} cancelled.", reservationId);

        return toResponse(updated);
    }

    /**
     * Retrieves a reservation by ID.
     */
    @Transactional(readOnly = true)
    public ReservationResponse getReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));
        return toResponse(reservation);
    }

    /**
     * Returns all active reservations for a customer.
     */
    @Transactional(readOnly = true)
    public List<ReservationResponse> getActiveReservationsForCustomer(String customerName) {
        return reservationRepository
                .findByCustomerNameAndStatus(customerName, ReservationStatus.ACTIVE)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private void validateRequest(ReservationRequest request) {
        if (request.getNumberOfDays() <= 0) {
            throw new InvalidReservationException("Number of days must be at least 1.");
        }
        if (request.getStartDateTime() == null) {
            throw new InvalidReservationException("Start date/time must not be null.");
        }
        if (request.getStartDateTime().isBefore(LocalDateTime.now())) {
            throw new InvalidReservationException("Reservation cannot start in the past.");
        }
    }

    /**
     * Selects the first car of the given type that is NOT busy in [start, end).
     * This is intentionally simple — a production system might prefer least-used
     * or nearest-to-return, but that's premature optimization without data.
     */
    private Car pickAvailableCar(CarType carType, LocalDateTime start, LocalDateTime end) {
        List<Long> busyCarIds = reservationRepository.findBusyCarIdsByTypeAndPeriod(
                carType, ReservationStatus.ACTIVE, start, end);

        return carRepository.findByType(carType).stream()
                .filter(car -> !busyCarIds.contains(car.getId()))
                .findFirst()
                .orElseThrow(() -> new CarNotAvailableException(carType));
    }

    private ReservationResponse toResponse(Reservation r) {
        Car car = r.getCar();
        return ReservationResponse.builder()
                .reservationId(r.getId())
                .carId(car.getId())
                .licensePlate(car.getLicensePlate())
                .carModel(car.getModel())
                .carType(car.getType())
                .customerName(r.getCustomerName())
                .startDateTime(r.getStartDateTime())
                .endDateTime(r.getEndDateTime())
                .numberOfDays(r.getNumberOfDays())
                .status(r.getStatus())
                .build();
    }
}
