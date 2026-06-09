package com.carrental.controller;

import com.carrental.dto.AvailabilityResponse;
import com.carrental.dto.ReservationRequest;
import com.carrental.dto.ReservationResponse;
import com.carrental.enums.CarType;
import com.carrental.service.ReservationService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reservations")
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationService reservationService;

    /**
     * POST /api/v1/reservations
     * Make a new car reservation.
     */
    @PostMapping
    public ResponseEntity<ReservationResponse> makeReservation(
            @Valid @RequestBody ReservationRequest request) {
        ReservationResponse response = reservationService.makeReservation(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * GET /api/v1/reservations/{id}
     * Retrieve a specific reservation.
     */
    @GetMapping("/{id}")
    public ResponseEntity<ReservationResponse> getReservation(@PathVariable Long id) {
        return ResponseEntity.ok(reservationService.getReservation(id));
    }

    /**
     * DELETE /api/v1/reservations/{id}
     * Cancel an active reservation.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<ReservationResponse> cancelReservation(@PathVariable Long id) {
        return ResponseEntity.ok(reservationService.cancelReservation(id));
    }

    /**
     * GET /api/v1/reservations/availability?carType=SUV&start=...&days=3
     * Check availability without making a reservation.
     */
    @GetMapping("/availability")
    public ResponseEntity<AvailabilityResponse> checkAvailability(
            @RequestParam CarType carType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam int days) {
        return ResponseEntity.ok(reservationService.checkAvailability(carType, start, days));
    }

    /**
     * GET /api/v1/reservations/customer/{name}
     * Get all active reservations for a customer.
     */
    @GetMapping("/customer/{name}")
    public ResponseEntity<List<ReservationResponse>> getCustomerReservations(
            @PathVariable String name) {
        return ResponseEntity.ok(reservationService.getActiveReservationsForCustomer(name));
    }
}
