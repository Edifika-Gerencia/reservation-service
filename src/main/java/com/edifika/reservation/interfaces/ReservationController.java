package com.edifika.reservation.interfaces;

import com.edifika.reservation.application.ReservationService;
import com.edifika.reservation.domain.CommonArea;
import com.edifika.reservation.interfaces.Dtos.*;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ReservationController {

    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    // ----- Areas comunes -----
    @GetMapping("/common-areas")
    public List<CommonArea> areas(@RequestParam(required = false) Long buildingId) {
        return service.listAreas(buildingId);
    }

    @PostMapping("/common-areas")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public CommonArea createArea(@Valid @RequestBody AreaRequest r) {
        return service.createArea(r);
    }

    @PutMapping("/common-areas/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public CommonArea updateArea(@PathVariable Long id, @Valid @RequestBody AreaRequest r) {
        return service.updateArea(id, r);
    }

    @DeleteMapping("/common-areas/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deactivateArea(@PathVariable Long id) {
        service.deactivateArea(id);
    }

    @GetMapping("/common-areas/{id}/availability")
    public List<Slot> availability(@PathVariable Long id, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.occupied(id, date);
    }

    // ----- Reservas -----
    @GetMapping("/reservations")
    public List<ReservationView> reservations(@RequestParam(required = false) Long buildingId) {
        return service.list(buildingId);
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationView create(@Valid @RequestBody ReservationRequest r) {
        var res = service.create(r);
        return service.view(res, service.areaName(res.getCommonAreaId()));
    }

    @PutMapping("/reservations/{id}/cancel")
    public ReservationView cancel(@PathVariable Long id) {
        var res = service.cancel(id);
        return service.view(res, service.areaName(res.getCommonAreaId()));
    }
}
