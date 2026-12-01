package com.edifika.reservation.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalTime;

@Entity
@Table(name = "common_areas")
@Getter @Setter
public class CommonArea {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false) private Long buildingId;
    @Column(nullable = false, length = 80) private String name;
    @Column(length = 500) private String description;
    @Column(nullable = false) private Integer capacity;
    @Column(nullable = false) private LocalTime openTime;
    @Column(nullable = false) private LocalTime closeTime;
    @Column(nullable = false) private Integer maxHours;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal price = BigDecimal.ZERO;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal penaltyAmount = BigDecimal.ZERO;
    @Column(nullable = false) private boolean active = true;
}
