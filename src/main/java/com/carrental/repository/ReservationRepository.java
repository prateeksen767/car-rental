package com.carrental.repository;

import com.carrental.enums.CarType;
import com.carrental.enums.ReservationStatus;
import com.carrental.model.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /**
     * Counts how many cars of a given type are ALREADY RESERVED (ACTIVE) during
     * any part of the requested window.
     *
     * Overlap condition (Allen's interval algebra):
     *   Two intervals [A,B] and [C,D] overlap when A < D AND C < B
     *   i.e., the requested window starts before an existing one ends,
     *        AND an existing one starts before the requested window ends.
     *
     * This is the most critical query in the system. Using strict < (not <=)
     * means a car returned at 10:00 can be picked up at 10:00 (no gap needed).
     */
    @Query("SELECT COUNT(DISTINCT r.car.id) FROM Reservation r " +
            "WHERE r.car.type = :carType " +
            "AND r.status = :status " +
            "AND r.startDateTime < :end " +
            "AND r.endDateTime > :start")
    long countOverlappingActiveReservations(
            @Param("carType") CarType carType,
            @Param("status") ReservationStatus status,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end
    );

    /**
     * Returns the IDs of cars already booked in the requested window,
     * used to pick a specific available car to assign.
     */
    @Query("SELECT r.car.id FROM Reservation r " +
            "WHERE r.car.type = :carType " +
            "AND r.status = :status " +
            "AND r.startDateTime < :end " +
            "AND r.endDateTime > :start")
    List<Long> findBusyCarIdsByTypeAndPeriod(
            @Param("carType") CarType carType,
            @Param("status") ReservationStatus status,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end
    );

    List<Reservation> findByCarId(Long carId);

    List<Reservation> findByCustomerNameAndStatus(String customerName, ReservationStatus status);
}
