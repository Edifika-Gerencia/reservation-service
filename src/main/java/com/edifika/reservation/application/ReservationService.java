package com.edifika.reservation.application;

import com.edifika.reservation.domain.CommonArea;
import com.edifika.reservation.domain.Reservation;
import com.edifika.reservation.infrastructure.CommonAreaRepository;
import com.edifika.reservation.infrastructure.ReservationRepository;
import com.edifika.reservation.interfaces.Dtos.*;
import com.edifika.reservation.shared.client.PaymentClient;
import com.edifika.reservation.shared.client.ResidentialClient;
import com.edifika.reservation.shared.exception.BusinessException;
import com.edifika.reservation.shared.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class ReservationService {

    private final CommonAreaRepository areas;
    private final ReservationRepository reservations;
    private final ResidentialClient residential;
    private final PaymentClient payments;

    public ReservationService(CommonAreaRepository areas, ReservationRepository reservations, ResidentialClient residential, PaymentClient payments) {
        this.payments = payments;
        this.areas = areas;
        this.reservations = reservations;
        this.residential = residential;
    }

    // ---------------- Areas comunes ----------------
    @Transactional(readOnly = true)
    public List<CommonArea> listAreas(Long buildingId) {
        if (CurrentUser.isAdmin()) {
            if (buildingId != null) { requireBuilding(buildingId); return areas.findByBuildingId(buildingId); }
            var owned = myBuildingIds();
            return owned.isEmpty() ? List.of() : areas.findByBuildingIdIn(owned);
        }
        var mine = myBuildingIds();
        if (buildingId != null) {
            if (!mine.contains(buildingId)) throw BusinessException.forbidden("No tienes acceso a este edificio");
            return areas.findByBuildingId(buildingId).stream().filter(CommonArea::isActive).toList();
        }
        return areas.findByBuildingIdIn(mine).stream().filter(CommonArea::isActive).toList();
    }

    public CommonArea createArea(AreaRequest r) {
        requireBuilding(r.buildingId());
        validateArea(r);
        if (areas.existsByBuildingIdAndNameIgnoreCase(r.buildingId(), r.name().trim()))
            throw BusinessException.conflict("Ya existe un area con ese nombre en el edificio");
        var a = new CommonArea();
        apply(a, r);
        return areas.save(a);
    }

    public CommonArea updateArea(Long id, AreaRequest r) {
        validateArea(r);
        var a = areas.findById(id).orElseThrow(() -> BusinessException.notFound("Area comun no encontrada"));
        requireBuilding(a.getBuildingId());
        requireBuilding(r.buildingId());
        apply(a, r);
        return areas.save(a);
    }

    public void deactivateArea(Long id) {
        var a = areas.findById(id).orElseThrow(() -> BusinessException.notFound("Area comun no encontrada"));
        requireBuilding(a.getBuildingId());
        a.setActive(false);
        areas.save(a);
    }

    private void validateArea(AreaRequest r) {
        if (!r.closeTime().isAfter(r.openTime()))
            throw new BusinessException("La hora de cierre debe ser posterior a la de apertura");
        long hours = Duration.between(r.openTime(), r.closeTime()).toHours();
        if (r.maxHours() > Math.max(hours, 1))
            throw new BusinessException("Las horas maximas por reserva exceden el horario de atencion");
    }

    private void apply(CommonArea a, AreaRequest r) {
        a.setBuildingId(r.buildingId());
        a.setName(r.name().trim());
        a.setDescription(r.description());
        a.setCapacity(r.capacity());
        a.setOpenTime(r.openTime());
        a.setCloseTime(r.closeTime());
        a.setMaxHours(r.maxHours());
        a.setPrice(r.price());
        a.setPenaltyAmount(r.penaltyAmount());
        if (r.active() != null) a.setActive(r.active());
    }

    // ---------------- Reservas ----------------
    public Reservation create(ReservationRequest r) {
        var area = areas.findForUpdate(r.commonAreaId()).orElseThrow(() -> BusinessException.notFound("Area comun no encontrada"));
        if (!area.isActive()) throw new BusinessException("El area comun no esta disponible");

        // el usuario solo reserva desde un departamento donde vive (el admin puede reservar por cualquiera)
        Long userId = CurrentUser.id();
        if (!CurrentUser.isAdmin()) {
            boolean mine = residential.myUnits().stream()
                    .anyMatch(u -> u.idUnit().equals(r.unitId()) && u.idBuilding().equals(area.getBuildingId()));
            if (!mine) throw BusinessException.forbidden("El departamento no te pertenece o no es de este edificio");
            // vecino con deuda no puede reservar: cuotas vencidas con saldo de ESTE departamento (incluidas las de
            // reservas, igual que la web). El ADMIN puede reservar aunque haya deuda.
            var debt = payments.debtStatus(r.unitId());
            if (debt.hasDebt()) {
                var amount = debt.overdueAmount().setScale(2, java.math.RoundingMode.HALF_UP);
                throw new BusinessException("Tienes cuotas vencidas por S/ " + amount.toPlainString() + ". Regulariza tu pago para reservar.", 409,
                        java.util.Map.of("code", "DEBT_PENDING", "overdueAmount", amount, "overdueFeesCount", debt.overdueFeesCount()));
            }
        } else {
            requireBuilding(area.getBuildingId());
            boolean exists = residential.unitsByBuilding(area.getBuildingId()).stream().anyMatch(u -> u.idUnit().equals(r.unitId()));
            if (!exists) throw new BusinessException("El departamento no pertenece al edificio del area comun");
        }

        if (!r.endTime().isAfter(r.startTime())) throw new BusinessException("La hora fin debe ser posterior a la hora inicio");
        if (r.startTime().isBefore(area.getOpenTime()) || r.endTime().isAfter(area.getCloseTime()))
            throw new BusinessException("El horario debe estar entre " + area.getOpenTime() + " y " + area.getCloseTime());
        long minutes = Duration.between(r.startTime(), r.endTime()).toMinutes();
        if (minutes > area.getMaxHours() * 60L)
            throw new BusinessException("La reserva no puede exceder " + area.getMaxHours() + " hora(s)");
        if (LocalDateTime.of(r.reservationDate(), r.startTime()).isBefore(LocalDateTime.now()))
            throw new BusinessException("No se puede reservar en una fecha/hora pasada");
        if (reservations.countOverlapping(area.getId(), r.reservationDate(), r.startTime(), r.endTime()) > 0)
            throw BusinessException.conflict("El horario se superpone con otra reserva del area");

        var res = new Reservation();
        res.setCommonAreaId(area.getId());
        res.setBuildingId(area.getBuildingId());
        res.setUnitId(r.unitId());
        res.setUserId(userId);
        res.setReservationDate(r.reservationDate());
        res.setStartTime(r.startTime());
        res.setEndTime(r.endTime());
        res.setNotes(r.notes());
        // precio: tarifa del area por hora reservada
        res.setPrice(area.getPrice().multiply(java.math.BigDecimal.valueOf(minutes))
                .divide(java.math.BigDecimal.valueOf(60), 2, java.math.RoundingMode.HALF_UP));
        res = reservations.save(res);
        // el costo de la reserva se cobra al departamento (aparece en "Cobros"); si falla, se revierte la reserva
        if (res.getPrice().signum() > 0)
            payments.createFee(res.getId(), res.getBuildingId(), res.getUnitId(), res.getPrice(), res.getReservationDate(),
                    "Reserva " + area.getName() + " " + res.getReservationDate() + " " + res.getStartTime() + "-" + res.getEndTime());
        return res;
    }

    /** Cancela. Si falta menos de 24 h para el inicio se aplica la penalidad del area. */
    public Reservation cancel(Long id) {
        var res = reservations.findById(id).orElseThrow(() -> BusinessException.notFound("Reserva no encontrada"));
        if (!CurrentUser.isAdmin() && !res.getUserId().equals(CurrentUser.id()))
            throw BusinessException.forbidden("Solo puedes cancelar tus propias reservas");
        if (CurrentUser.isAdmin()) requireBuilding(res.getBuildingId());
        if (!"ACTIVE".equals(res.getStatus())) throw new BusinessException("La reserva ya no esta activa");
        var start = LocalDateTime.of(res.getReservationDate(), res.getStartTime());
        if (!start.isAfter(LocalDateTime.now())) throw new BusinessException("La reserva ya inicio o finalizo");
        res.setStatus("CANCELLED");
        res.setCancelledAt(LocalDateTime.now());
        if (start.isBefore(LocalDateTime.now().plusHours(24))) {
            var area = areas.findById(res.getCommonAreaId()).orElse(null);
            if (area != null && area.getPenaltyAmount().signum() > 0) {
                res.setPenaltyApplied(true);
                res.setPenaltyAmount(area.getPenaltyAmount());
            }
        }
        res = reservations.save(res);
        if (res.getPrice().signum() > 0)   // el cobro desaparece; si hay penalidad, queda solo la penalidad
            payments.cancelFee(res.getId(), res.isPenaltyApplied() ? res.getPenaltyAmount() : BigDecimal.ZERO,
                    "Penalidad por cancelacion tardia de la reserva del " + res.getReservationDate());
        return res;
    }

    @Transactional(readOnly = true)
    public List<ReservationView> list(Long buildingId) {
        List<Reservation> base;
        if (CurrentUser.isAdmin()) {
            var owned = myBuildingIds();
            base = reservations.findAllByOrderByReservationDateDescStartTimeDesc().stream()
                    .filter(r -> owned.contains(r.getBuildingId()) && (buildingId == null || r.getBuildingId().equals(buildingId))).toList();
        } else
            base = reservations.findByUserIdOrderByReservationDateDescStartTimeDesc(CurrentUser.id());
        Map<Long, String> names = areas.findAllById(base.stream().map(Reservation::getCommonAreaId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(CommonArea::getId, CommonArea::getName));
        return base.stream().map(r -> view(r, names.getOrDefault(r.getCommonAreaId(), "-"))).toList();
    }

    /** Franjas ocupadas de un area en una fecha (para mostrar disponibilidad). */
    @Transactional(readOnly = true)
    public List<Slot> occupied(Long areaId, LocalDate date) {
        var area = areas.findById(areaId).orElseThrow(() -> BusinessException.notFound("Area comun no encontrada"));
        requireBuilding(area.getBuildingId());
        return reservations.findByCommonAreaIdAndReservationDateAndStatus(areaId, date, "ACTIVE").stream()
                .sorted(Comparator.comparing(Reservation::getStartTime))
                .map(r -> new Slot(r.getStartTime(), r.getEndTime())).toList();
    }

    public ReservationView view(Reservation r, String areaName) {
        String status = r.getStatus();
        if ("ACTIVE".equals(status) && LocalDateTime.of(r.getReservationDate(), r.getEndTime()).isBefore(LocalDateTime.now()))
            status = "COMPLETED";
        return new ReservationView(r.getId(), r.getCommonAreaId(), areaName, r.getBuildingId(), r.getUnitId(), r.getUserId(),
                r.getReservationDate(), r.getStartTime(), r.getEndTime(), status, r.getPrice(), r.isPenaltyApplied(),
                r.getPenaltyAmount(), r.getNotes());
    }

    public String areaName(Long id) {
        return areas.findById(id).map(CommonArea::getName).orElse("-");
    }

    /** Administrador: SUS edificios. Residente: donde vive. */
    private Set<Long> myBuildingIds() {
        if (CurrentUser.isAdmin()) return residential.myBuildings().stream().filter(ResidentialClient.Building::premium)
                .map(ResidentialClient.Building::idBuilding).collect(Collectors.toSet());
        return residential.myUnits().stream().map(ResidentialClient.UserUnit::idBuilding).collect(Collectors.toSet());
    }

    private void requireBuilding(Long buildingId) {
        if (!myBuildingIds().contains(buildingId)) throw BusinessException.forbidden("No tienes acceso a este edificio");
    }
}
