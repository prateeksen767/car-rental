package com.carrental.model;

import com.carrental.enums.ReservationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * Represents a car reservation.
 *
 * Design decisions:
 * - startDateTime and endDateTime are stored explicitly so overlap detection
 *   is a simple range query — no need to compute end time on the fly.
 * - The status field supports cancellation and completion lifecycle without
 *   physical deletion, preserving audit history.
 * - The relationship to Car is Many-to-One: one car can have many reservations
 *   over its lifetime, but only one active reservation at any given time window.
 */
@Entity
@Table(name = "reservations",
        indexes = {
                // Change start_date_time -> startDateTime, and end_date_time -> endDateTime
                @Index(name = "idx_car_status_dates", columnList = "car_id, status, startDateTime, endDateTime")
        })
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "car_id", nullable = false)
    private Car car;

    @Column(nullable = false)
    private String customerName;

    @Column(nullable = false)
    private LocalDateTime startDateTime;

    @Column(nullable = false)
    private LocalDateTime endDateTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    /**
     * Derived field — number of rental days requested.
     * Stored to avoid recomputation and to preserve the original intent.
     */
    @Column(nullable = false)
    private int numberOfDays;
}
