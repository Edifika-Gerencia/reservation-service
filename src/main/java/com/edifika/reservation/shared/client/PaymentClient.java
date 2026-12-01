package com.edifika.reservation.shared.client;

import com.edifika.reservation.shared.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

/** Cliente del servicio Payment: cada reserva con costo genera un cobro para el departamento (y se anula al cancelar). */
@Component
public class PaymentClient {
    private final RestClient client;

    public PaymentClient(@Value("${services.payment.url}") String url, @Value("${internal.service-key:}") String key) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(3));
        f.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().baseUrl(url).requestFactory(f).defaultHeader("X-Service-Key", key).build();
    }

    public void createFee(Long reservationId, Long buildingId, Long unitId, BigDecimal amount, LocalDate date, String description) {
        call(() -> client.post().uri("/api/v1/payments/internal/reservations/{id}/fee", reservationId)
                .body(Map.of("buildingId", buildingId, "unitId", unitId, "amount", amount, "date", date.toString(), "description", description))
                .retrieve().toBodilessEntity());
    }

    /** @param penalty penalidad por cancelacion tardia (0 si no aplica): el cobro se anula o queda solo la penalidad */
    public void cancelFee(Long reservationId, BigDecimal penalty, String description) {
        call(() -> client.post().uri("/api/v1/payments/internal/reservations/{id}/fee/cancel", reservationId)
                .body(Map.of("penalty", penalty, "description", description))
                .retrieve().toBodilessEntity());
    }

    private void call(Runnable r) {
        try { r.run(); }
        catch (Exception e) { throw new BusinessException("No se pudo actualizar el cobro de la reserva en el servicio de pagos. Intenta de nuevo.", 502); }
    }
}
