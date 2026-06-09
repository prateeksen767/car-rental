package com.carrental.dto;

import com.carrental.enums.CarType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.*;
import java.time.LocalDateTime;

/**
 * Inbound DTO for reservation creation.
 * Keeps the API contract separate from the domain model.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReservationRequest {

    @NotNull(message = "Car type is required")
    private CarType carType;

    @NotNull(message = "Start date/time is required")
    @Future(message = "Reservation must start in the future")
    private LocalDateTime startDateTime;

    @Positive(message = "Number of days must be positive")
    private int numberOfDays;

    @NotBlank(message = "Customer name is required")
    @Size(max = 100)
    private String customerName;
}
