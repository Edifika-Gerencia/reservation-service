package com.edifika.reservation.application;

import com.edifika.reservation.domain.CommonArea;
import com.edifika.reservation.domain.Reservation;
import com.edifika.reservation.infrastructure.CommonAreaRepository;
import com.edifika.reservation.infrastructure.ReservationRepository;
import com.edifika.reservation.interfaces.Dtos.ReservationRequest;
import com.edifika.reservation.shared.client.PaymentClient;
import com.edifika.reservation.shared.client.PaymentClient.DebtStatus;
import com.edifika.reservation.shared.client.ResidentialClient;
import com.edifika.reservation.shared.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Regla "vecino con deuda no puede reservar". */
class ReservationDebtRuleTest {
    private ReservationRepository reservations;
    private ResidentialClient residential;
    private PaymentClient payments;
    private ReservationService service;

    @BeforeEach
    void setUp() {
        var areas = mock(CommonAreaRepository.class);
        reservations = mock(ReservationRepository.class);
        residential = mock(ResidentialClient.class);
        payments = mock(PaymentClient.class);
        service = new ReservationService(areas, reservations, residential, payments);
        var area = new CommonArea();
        area.setId(5L);
        area.setBuildingId(1L);
        area.setName("Parrilla");
        area.setCapacity(10);
        area.setOpenTime(LocalTime.of(0, 0));
        area.setCloseTime(LocalTime.of(23, 59));
        area.setMaxHours(4);
        when(areas.findForUpdate(5L)).thenReturn(Optional.of(area));
        when(reservations.save(any())).thenAnswer(i -> { Reservation r = i.getArgument(0); r.setId(99L); return r; });
        when(residential.myUnits()).thenReturn(List.of(new ResidentialClient.UserUnit(1L, 101L, 1L, 101, 7L, "ACTIVE", "OWNER")));
        when(residential.myBuildings()).thenReturn(List.of(new ResidentialClient.Building(1L, true)));
        when(residential.unitsByBuilding(1L)).thenReturn(List.of(new ResidentialClient.Unit(101L, 1L, 101, 1, null, null, "ACTIVE")));
    }

    @AfterEach
    void tearDown() { SecurityContextHolder.clearContext(); }

    private static void as(Long id, String role) {
        var auth = new UsernamePasswordAuthenticationToken("u@test.com", null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        auth.setDetails(id);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private static ReservationRequest req() {
        return new ReservationRequest(5L, 101L, LocalDate.now().plusDays(3), LocalTime.of(10, 0), LocalTime.of(12, 0), null);
    }

    @Test
    void residentWithOverdueFeesGets409WithClearMessage() {
        as(7L, "OWNER");
        when(payments.debtStatus(101L)).thenReturn(new DebtStatus(true, new BigDecimal("300"), 2));
        assertThatThrownBy(() -> service.create(req()))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(409);
                    assertThat(e.getMessage()).isEqualTo("Tienes cuotas vencidas por S/ 300.00. Regulariza tu pago para reservar.");
                    assertThat(e.getDetails()).containsEntry("code", "DEBT_PENDING")
                            .containsEntry("overdueAmount", new BigDecimal("300.00"))
                            .containsEntry("overdueFeesCount", 2);
                });
        verify(reservations, never()).save(any());
    }

    @Test
    void residentWithoutDebtCanReserve() {
        as(7L, "OWNER");
        when(payments.debtStatus(101L)).thenReturn(new DebtStatus(false, BigDecimal.ZERO, 0));
        assertThat(service.create(req()).getId()).isEqualTo(99L);
    }

    @Test
    void overdueReservationChargeAlsoBlocks() {
        // payment-service cuenta las cuotas de reservas vencidas con saldo (misma regla que la web)
        as(7L, "TENANT");
        when(payments.debtStatus(101L)).thenReturn(new DebtStatus(true, new BigDecimal("40"), 1));
        assertThatThrownBy(() -> service.create(req()))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
    }

    @Test
    void paymentServiceDownBlocksWith503() {
        as(7L, "OWNER");
        when(payments.debtStatus(101L)).thenThrow(new BusinessException(PaymentClient.DEBT_CHECK_UNAVAILABLE, 503));
        assertThatThrownBy(() -> service.create(req()))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(503));
        verify(reservations, never()).save(any());
    }

    @Test
    void adminCanReserveEvenWithDebt() {
        as(1L, "ADMIN");
        when(payments.debtStatus(anyLong())).thenReturn(new DebtStatus(true, new BigDecimal("300"), 2));
        assertThat(service.create(req()).getId()).isEqualTo(99L);
        verify(payments, never()).debtStatus(anyLong());
    }

    @Test
    void debtIsCheckedOnlyForTheReservationUnit() {
        as(7L, "OWNER");
        when(payments.debtStatus(101L)).thenReturn(new DebtStatus(false, BigDecimal.ZERO, 0));
        service.create(req());
        verify(payments).debtStatus(101L);
        verifyNoMoreInteractions(payments);
    }
}
