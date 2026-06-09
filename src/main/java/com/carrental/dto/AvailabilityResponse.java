package com.carrental.dto;

import com.carrental.enums.CarType;
import lombok.AllArgsConstructor;
import com.carrental.enums.CarType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AvailabilityResponse {

    private CarType carType;
    private long totalCars;
    private long reservedCars;
    private long availableCars;
    private LocalDateTime from;
    private LocalDateTime to;

    public boolean hasAvailability() {
        return availableCars > 0;
    }
}
