package com.edifika.reservation.interfaces;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public final class Dtos {
    private Dtos() {}

    public record AreaRequest(
            @NotNull Long buildingId,
            @NotBlank @Size(max = 80) String name,
            @Size(max = 500) String description,
            @NotNull @Min(1) Integer capacity,
            @NotNull LocalTime openTime,
            @NotNull LocalTime closeTime,
            @NotNull @Min(1) @Max(24) Integer maxHours,
            @NotNull @DecimalMin("0.00") BigDecimal price,
            @NotNull @DecimalMin("0.00") BigDecimal penaltyAmount,
            Boolean active) {}

    public record ReservationRequest(
            @NotNull Long commonAreaId,
            @NotNull Long unitId,
            @NotNull LocalDate reservationDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @Size(max = 300) String notes) {}

    public record ReservationView(
            Long id, Long commonAreaId, String commonAreaName, Long buildingId, Long unitId, Long userId,
            LocalDate reservationDate, LocalTime startTime, LocalTime endTime, String status,
            BigDecimal price, boolean penaltyApplied, BigDecimal penaltyAmount, String notes) {}

    public record Slot(LocalTime startTime, LocalTime endTime) {}
}
