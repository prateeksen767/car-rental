package com.carrental.dto;

import com.carrental.enums.CarType;
import com.carrental.enums.ReservationStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReservationResponse {

    private Long reservationId;
    private Long carId;
    private String licensePlate;
    private String carModel;
    private CarType carType;
    private String customerName;
    private LocalDateTime startDateTime;
    private LocalDateTime endDateTime;
    private int numberOfDays;
    private ReservationStatus status;
}
