package com.edifika.reservation.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "reservations", indexes = @Index(name = "idx_res_area_date", columnList = "commonAreaId,reservationDate"))
@Getter @Setter
public class Reservation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false) private Long commonAreaId;
    @Column(nullable = false) private Long buildingId;
    @Column(nullable = false) private Long unitId;
    @Column(nullable = false) private Long userId;
    @Column(nullable = false) private LocalDate reservationDate;
    @Column(nullable = false) private LocalTime startTime;
    @Column(nullable = false) private LocalTime endTime;
    /** ACTIVE | CANCELLED (COMPLETED se calcula cuando una reserva ACTIVE ya termino) */
    @Column(nullable = false, length = 20) private String status = "ACTIVE";
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal price = BigDecimal.ZERO;
    @Column(nullable = false) private boolean penaltyApplied = false;
    @Column(precision = 12, scale = 2) private BigDecimal penaltyAmount = BigDecimal.ZERO;
    @Column(length = 300) private String notes;
    @Column(nullable = false) private LocalDateTime createdAt = LocalDateTime.now();
    private LocalDateTime cancelledAt;
}
