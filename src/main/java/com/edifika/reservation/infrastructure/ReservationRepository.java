package com.edifika.reservation.infrastructure;

import com.edifika.reservation.domain.Reservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** Reservas ACTIVE del area que se superponen con [start, end) en la fecha. */
    @Query("select count(r) from Reservation r where r.commonAreaId = :areaId and r.reservationDate = :date "
            + "and r.status = 'ACTIVE' and r.startTime < :end and r.endTime > :start")
    long countOverlapping(Long areaId, LocalDate date, LocalTime start, LocalTime end);

    List<Reservation> findByCommonAreaIdAndReservationDateAndStatus(Long areaId, LocalDate date, String status);
    List<Reservation> findByUserIdOrderByReservationDateDescStartTimeDesc(Long userId);
    List<Reservation> findAllByOrderByReservationDateDescStartTimeDesc();
    List<Reservation> findByBuildingIdOrderByReservationDateDescStartTimeDesc(Long buildingId);
    boolean existsByCommonAreaIdAndStatus(Long areaId, String status);
}
