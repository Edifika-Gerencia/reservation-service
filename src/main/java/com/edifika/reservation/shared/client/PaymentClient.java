package com.edifika.reservation.shared.client;

import com.edifika.reservation.shared.exception.BusinessException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;

/** Cliente del servicio Payment: cada reserva con costo genera un cobro para el departamento (y se anula al cancelar). */
@Component
public class PaymentClient {
    private static final Logger LOG = LoggerFactory.getLogger(PaymentClient.class);
    private final RestClient client;

    /** Respuesta de GET /api/v1/payments/internal/units/{unitId}/debt-status */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DebtStatus(boolean hasDebt, BigDecimal overdueAmount, int overdueFeesCount) {}

    /** Mensaje generico al residente cuando no se puede consultar Payment (caido, dormido o clave rechazada). */
    public static final String DEBT_CHECK_UNAVAILABLE = "No pudimos validar tu estado de pagos. Intenta nuevamente en unos minutos.";

    /**
     * Timeouts pensados para Render gratis: el servicio de pagos puede estar dormido y tardar ~30-50 s en
     * despertar, por eso la lectura espera hasta 50 s por defecto. Configurables por propiedad.
     */
    public PaymentClient(@Value("${services.payment.url}") String url, @Value("${internal.service-key:}") String key,
                         @Value("${services.payment.connect-timeout:10s}") Duration connectTimeout,
                         @Value("${services.payment.read-timeout:50s}") Duration readTimeout) {
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(connectTimeout);
        f.setReadTimeout(readTimeout);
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

    /**
     * Deuda vencida del departamento: cuotas vencidas con saldo &gt; 0, incluidas las de reservas (misma regla que la
     * tabla "Vencida" de la web). Un reintento si falla por timeout o conexion (p. ej. Payment despertando).
     * Si aun asi no responde, o rechaza la clave de servicio (401), no se puede verificar: 503 con mensaje generico.
     */
    public DebtStatus debtStatus(Long unitId) {
        for (int attempt = 1; ; attempt++) {
            try {
                var status = client.get().uri("/api/v1/payments/internal/units/{id}/debt-status", unitId).retrieve().body(DebtStatus.class);
                if (status == null) throw new IllegalStateException("respuesta vacia");
                return status;
            } catch (ResourceAccessException e) {
                if (attempt < 2) {
                    LOG.warn("Payment no respondio al verificar la deuda del departamento {} ({}); reintentando", unitId, e.getMessage());
                    continue;
                }
                LOG.error("Payment no respondio al verificar la deuda del departamento {} tras reintentar: {}", unitId, e.getMessage());
                throw new BusinessException(DEBT_CHECK_UNAVAILABLE, 503);
            } catch (Exception e) {
                LOG.error("No se pudo verificar la deuda del departamento {} en Payment: {}", unitId, e.getMessage());
                throw new BusinessException(DEBT_CHECK_UNAVAILABLE, 503);
            }
        }
    }

    private void call(Runnable r) {
        try { r.run(); }
        catch (Exception e) { throw new BusinessException("No se pudo actualizar el cobro de la reserva en el servicio de pagos. Intenta de nuevo.", 502); }
    }
}
