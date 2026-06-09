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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ReservationService.
 *
 * Design:
 * - Pure Mockito — no Spring context, runs in milliseconds.
 * - Nested test classes group scenarios by feature area.
 * - Each test verifies ONE behavior (SRP for tests).
 * - AssertJ for fluent, readable assertions.
 */
@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private CarRepository carRepository;

    @InjectMocks
    private ReservationService reservationService;

    // ── Shared fixtures ────────────────────────────────────────────────────────

    private static final LocalDateTime FUTURE_DATE = LocalDateTime.now().plusDays(1);

    private Car sedan(long id, String plate) {
        return Car.builder().id(id).licensePlate(plate).type(CarType.SEDAN).model("Toyota Camry").build();
    }

    private Car suv(long id, String plate) {
        return Car.builder().id(id).licensePlate(plate).type(CarType.SUV).model("Ford Explorer").build();
    }

    private Car van(long id, String plate) {
        return Car.builder().id(id).licensePlate(plate).type(CarType.VAN).model("Mercedes Vito").build();
    }

    private ReservationRequest sedanRequest(LocalDateTime start, int days) {
        return ReservationRequest.builder()
                .carType(CarType.SEDAN)
                .startDateTime(start)
                .numberOfDays(days)
                .customerName("Alice")
                .build();
    }

    private Reservation buildActiveReservation(long id, Car car, LocalDateTime start, int days) {
        return Reservation.builder()
                .id(id)
                .car(car)
                .customerName("Alice")
                .startDateTime(start)
                .endDateTime(start.plusDays(days))
                .numberOfDays(days)
                .status(ReservationStatus.ACTIVE)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // makeReservation tests
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("makeReservation()")
    class MakeReservationTests {

        @Test
        @DisplayName("Should create reservation when a car of the requested type is available")
        void shouldCreateReservationWhenCarIsAvailable() {
            Car car = sedan(1L, "SED-001");
            Reservation saved = buildActiveReservation(10L, car, FUTURE_DATE, 3);

            when(carRepository.countByType(CarType.SEDAN)).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(0L);
            when(carRepository.findByType(CarType.SEDAN)).thenReturn(Collections.singletonList(car));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(reservationRepository.save(any())).thenReturn(saved);

            ReservationResponse result = reservationService.makeReservation(
                    sedanRequest(FUTURE_DATE, 3));

            assertThat(result.getReservationId()).isEqualTo(10L);
            assertThat(result.getCarType()).isEqualTo(CarType.SEDAN);
            assertThat(result.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
            assertThat(result.getNumberOfDays()).isEqualTo(3);
        }

        @Test
        @DisplayName("Should calculate endDateTime as start + numberOfDays")
        void shouldSetCorrectEndDateTime() {
            Car car = sedan(1L, "SED-001");
            LocalDateTime start = FUTURE_DATE;
            int days = 5;

            when(carRepository.countByType(any())).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(any(), any(), any(), any()))
                    .thenReturn(0L);
            when(carRepository.findByType(any())).thenReturn(Collections.singletonList(car));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(any(), any(), any(), any()))
                    .thenReturn(Collections.emptyList());

            ArgumentCaptor<Reservation> captor = ArgumentCaptor.forClass(Reservation.class);
            Reservation saved = buildActiveReservation(1L, car, start, days);
            when(reservationRepository.save(captor.capture())).thenReturn(saved);

            reservationService.makeReservation(sedanRequest(start, days));

            Reservation captured = captor.getValue();
            assertThat(captured.getEndDateTime()).isEqualTo(start.plusDays(days));
        }

        @Test
        @DisplayName("Should throw CarNotAvailableException when all cars of the type are reserved")
        void shouldThrowWhenAllCarsAreReserved() {
            // Fleet has 2 sedans, both booked
            when(carRepository.countByType(CarType.SEDAN)).thenReturn(2L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(2L);

            assertThatThrownBy(() ->
                    reservationService.makeReservation(sedanRequest(FUTURE_DATE, 3)))
                    .isInstanceOf(CarNotAvailableException.class)
                    .hasMessageContaining("SEDAN");
        }

        @Test
        @DisplayName("Should throw CarNotAvailableException when no cars of the type exist in the fleet")
        void shouldThrowWhenFleetHasNoCarsOfThatType() {
            when(carRepository.countByType(CarType.VAN)).thenReturn(0L);

            ReservationRequest request = ReservationRequest.builder()
                    .carType(CarType.VAN)
                    .startDateTime(FUTURE_DATE)
                    .numberOfDays(2)
                    .customerName("Bob")
                    .build();

            assertThatThrownBy(() -> reservationService.makeReservation(request))
                    .isInstanceOf(CarNotAvailableException.class)
                    .hasMessageContaining("VAN");
        }

        @Test
        @DisplayName("Should allow reservation when at least one car of the type is free")
        void shouldSucceedWhenAtLeastOneCarIsAvailable() {
            // 3 sedans, 2 already booked — 1 still available
            Car freeCar = sedan(3L, "SED-003");
            List<Car> allSedans = Arrays.asList(sedan(1L, "SED-001"), sedan(2L, "SED-002"), freeCar);

            when(carRepository.countByType(CarType.SEDAN)).thenReturn(3L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(2L); // only 2 of 3 are busy
            when(carRepository.findByType(CarType.SEDAN)).thenReturn(allSedans);
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(any(), any(), any(), any()))
                    .thenReturn(Arrays.asList(1L, 2L)); // IDs of busy cars
            Reservation saved = buildActiveReservation(11L, freeCar, FUTURE_DATE, 2);
            when(reservationRepository.save(any())).thenReturn(saved);

            ReservationResponse response = reservationService.makeReservation(
                    sedanRequest(FUTURE_DATE, 2));

            assertThat(response).isNotNull();
            // Verify the saved reservation was for car 3 (the free one)
            ArgumentCaptor<Reservation> captor = ArgumentCaptor.forClass(Reservation.class);
            verify(reservationRepository).save(captor.capture());
            assertThat(captor.getValue().getCar().getId()).isEqualTo(3L);
        }

        @Test
        @DisplayName("Should throw InvalidReservationException for zero days")
        void shouldThrowForZeroDays() {
            ReservationRequest request = sedanRequest(FUTURE_DATE, 0);

            assertThatThrownBy(() -> reservationService.makeReservation(request))
                    .isInstanceOf(InvalidReservationException.class)
                    .hasMessageContaining("at least 1");
        }

        @Test
        @DisplayName("Should throw InvalidReservationException for past start date")
        void shouldThrowForPastStartDate() {
            ReservationRequest request = sedanRequest(LocalDateTime.now().minusDays(1), 3);

            assertThatThrownBy(() -> reservationService.makeReservation(request))
                    .isInstanceOf(InvalidReservationException.class)
                    .hasMessageContaining("past");
        }

        @Test
        @DisplayName("Should assign an ACTIVE status to newly created reservation")
        void shouldAssignActiveStatus() {
            Car car = sedan(1L, "SED-001");
            when(carRepository.countByType(any())).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(any(), any(), any(), any()))
                    .thenReturn(0L);
            when(carRepository.findByType(any())).thenReturn(Collections.singletonList(car));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(any(), any(), any(), any()))
                    .thenReturn(Collections.emptyList());

            ArgumentCaptor<Reservation> captor = ArgumentCaptor.forClass(Reservation.class);
            when(reservationRepository.save(captor.capture()))
                    .thenAnswer(i -> {
                        Reservation r = i.getArgument(0);
                        r.setId(1L);
                        return r;
                    });

            reservationService.makeReservation(sedanRequest(FUTURE_DATE, 1));

            assertThat(captor.getValue().getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        }

        @Test
        @DisplayName("Reservations for different car types should not block each other")
        void shouldNotConflictAcrossDifferentCarTypes() {
            // All SUVs are fully booked — but we're asking for a SEDAN
            Car sedan = sedan(1L, "SED-001");

            when(carRepository.countByType(CarType.SEDAN)).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(0L); // No sedans are booked
            when(carRepository.findByType(CarType.SEDAN)).thenReturn(Collections.singletonList(sedan));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(reservationRepository.save(any()))
                    .thenReturn(buildActiveReservation(1L, sedan, FUTURE_DATE, 3));

            // Should succeed despite SUV being full
            assertThatCode(() ->
                    reservationService.makeReservation(sedanRequest(FUTURE_DATE, 3)))
                    .doesNotThrowAnyException();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // cancelReservation tests
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("cancelReservation()")
    class CancelReservationTests {

        @Test
        @DisplayName("Should cancel an active reservation and return CANCELLED status")
        void shouldCancelActiveReservation() {
            Car car = sedan(1L, "SED-001");
            Reservation active = buildActiveReservation(5L, car, FUTURE_DATE, 3);

            Reservation cancelled = buildActiveReservation(5L, car, FUTURE_DATE, 3);
            cancelled.setStatus(ReservationStatus.CANCELLED);

            when(reservationRepository.findById(5L)).thenReturn(Optional.of(active));
            when(reservationRepository.save(any())).thenReturn(cancelled);

            ReservationResponse result = reservationService.cancelReservation(5L);

            assertThat(result.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        }

        @Test
        @DisplayName("Should throw ReservationNotFoundException for non-existent ID")
        void shouldThrowWhenReservationNotFound() {
            when(reservationRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> reservationService.cancelReservation(99L))
                    .isInstanceOf(ReservationNotFoundException.class)
                    .hasMessageContaining("99");
        }

        @Test
        @DisplayName("Should throw InvalidReservationException when cancelling an already-cancelled reservation")
        void shouldThrowWhenAlreadyCancelled() {
            Car car = sedan(1L, "SED-001");
            Reservation already = buildActiveReservation(5L, car, FUTURE_DATE, 3);
            already.setStatus(ReservationStatus.CANCELLED);

            when(reservationRepository.findById(5L)).thenReturn(Optional.of(already));

            assertThatThrownBy(() -> reservationService.cancelReservation(5L))
                    .isInstanceOf(InvalidReservationException.class)
                    .hasMessageContaining("CANCELLED");
        }

        @Test
        @DisplayName("Should persist the status change to CANCELLED")
        void shouldPersistCancellation() {
            Car car = sedan(1L, "SED-001");
            Reservation active = buildActiveReservation(5L, car, FUTURE_DATE, 2);
            Reservation cancelled = buildActiveReservation(5L, car, FUTURE_DATE, 2);
            cancelled.setStatus(ReservationStatus.CANCELLED);

            when(reservationRepository.findById(5L)).thenReturn(Optional.of(active));
            when(reservationRepository.save(any())).thenReturn(cancelled);

            reservationService.cancelReservation(5L);

            ArgumentCaptor<Reservation> captor = ArgumentCaptor.forClass(Reservation.class);
            verify(reservationRepository).save(captor.capture());
            assertThat(captor.getValue().getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // checkAvailability tests
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("checkAvailability()")
    class CheckAvailabilityTests {

        @Test
        @DisplayName("Should return correct available count when some cars are reserved")
        void shouldReturnCorrectAvailableCount() {
            when(carRepository.countByType(CarType.SUV)).thenReturn(3L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SUV), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(1L);

            AvailabilityResponse response =
                    reservationService.checkAvailability(CarType.SUV, FUTURE_DATE, 2);

            assertThat(response.getTotalCars()).isEqualTo(3);
            assertThat(response.getReservedCars()).isEqualTo(1);
            assertThat(response.getAvailableCars()).isEqualTo(2);
            assertThat(response.hasAvailability()).isTrue();
        }

        @Test
        @DisplayName("hasAvailability() should return false when all cars are booked")
        void shouldReturnFalseWhenFullyBooked() {
            when(carRepository.countByType(CarType.VAN)).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(any(), any(), any(), any()))
                    .thenReturn(1L);

            AvailabilityResponse response =
                    reservationService.checkAvailability(CarType.VAN, FUTURE_DATE, 1);

            assertThat(response.getAvailableCars()).isEqualTo(0);
            assertThat(response.hasAvailability()).isFalse();
        }

        @Test
        @DisplayName("Should return zero available when fleet has no cars of that type")
        void shouldReturnZeroAvailableWithEmptyFleet() {
            when(carRepository.countByType(CarType.VAN)).thenReturn(0L);
            when(reservationRepository.countOverlappingActiveReservations(any(), any(), any(), any()))
                    .thenReturn(0L);

            AvailabilityResponse response =
                    reservationService.checkAvailability(CarType.VAN, FUTURE_DATE, 3);

            assertThat(response.getAvailableCars()).isEqualTo(0);
            assertThat(response.hasAvailability()).isFalse();
        }

        @Test
        @DisplayName("Availability window should equal start + numberOfDays")
        void shouldSetCorrectWindowInResponse() {
            LocalDateTime start = FUTURE_DATE;
            int days = 7;
            when(carRepository.countByType(any())).thenReturn(2L);
            when(reservationRepository.countOverlappingActiveReservations(any(), any(), any(), any()))
                    .thenReturn(0L);

            AvailabilityResponse response =
                    reservationService.checkAvailability(CarType.SEDAN, start, days);

            assertThat(response.getFrom()).isEqualTo(start);
            assertThat(response.getTo()).isEqualTo(start.plusDays(days));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Overlap / time boundary tests
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Interval overlap edge cases")
    class OverlapEdgeCaseTests {

        /**
         * This tests the query logic via mockito — full overlap semantics are
         * tested in the integration test (ReservationServiceIntegrationTest).
         */
        @Test
        @DisplayName("Availability query should use ACTIVE status filter")
        void shouldFilterByActiveStatusOnly() {
            Car car = sedan(1L, "SED-001");
            when(carRepository.countByType(CarType.SEDAN)).thenReturn(1L);
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(0L); // CANCELLED reservations are not counted
            when(carRepository.findByType(any())).thenReturn(Collections.singletonList(car));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(any(), any(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(reservationRepository.save(any()))
                    .thenReturn(buildActiveReservation(1L, car, FUTURE_DATE, 3));

            // A cancelled reservation should NOT block a new one
            assertThatCode(() ->
                    reservationService.makeReservation(sedanRequest(FUTURE_DATE, 3)))
                    .doesNotThrowAnyException();

            // Verify the query was called with ACTIVE, not any other status
            verify(reservationRepository).countOverlappingActiveReservations(
                    any(), eq(ReservationStatus.ACTIVE), any(), any());
        }

        @Test
        @DisplayName("Should NOT conflict when new reservation starts exactly when another ends")
        void shouldAllowBackToBackReservations() {
            // Car returned at T+3 days; new booking starts at exactly T+3 days
            // The overlap condition: existing.start < newEnd AND newStart < existing.end
            // With strict <, T+3 < T+3 is false → no overlap → available
            Car car = sedan(1L, "SED-001");
            when(carRepository.countByType(CarType.SEDAN)).thenReturn(1L);
            // DB reports 0 overlaps because of strict < boundary
            when(reservationRepository.countOverlappingActiveReservations(
                    eq(CarType.SEDAN), eq(ReservationStatus.ACTIVE), any(), any()))
                    .thenReturn(0L);
            when(carRepository.findByType(any())).thenReturn(Collections.singletonList(car));
            when(reservationRepository.findBusyCarIdsByTypeAndPeriod(any(), any(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(reservationRepository.save(any()))
                    .thenReturn(buildActiveReservation(2L, car, FUTURE_DATE.plusDays(3), 2));

            // New booking starts exactly when prior one ends → should succeed
            ReservationRequest back2back = sedanRequest(FUTURE_DATE.plusDays(3), 2);
            assertThatCode(() -> reservationService.makeReservation(back2back))
                    .doesNotThrowAnyException();
        }
    }
}
