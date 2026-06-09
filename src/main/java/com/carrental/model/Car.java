package com.carrental.model;

import com.carrental.enums.CarType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.persistence.*;

/**
 * Represents a physical car in the fleet.
 * Each Car has a unique identity (license plate) and belongs to a CarType category.
 *
 * Design note: Car is kept as a simple entity. Availability logic lives in the
 * service layer, not here — the entity should not know about reservations.
 */
@Entity
@Table(name = "cars")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Car {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String licensePlate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CarType type;

    // e.g. "Toyota Camry", "Ford Explorer"
    private String model;
}
