package com.edifika.reservation.shared.client;

import com.edifika.reservation.shared.exception.BusinessException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;

/** Llamada real HTTP a un Payment simulado con el HttpServer del JDK. */
class PaymentClientDebtStatusTest {
    private static final String KEY = "clave-correcta";
    private HttpServer server;
    private final AtomicReference<String> receivedKey = new AtomicReference<>();
    /** Cuantas de las primeras llamadas "se cuelgan" (simula Payment dormido en Render). */
    private final AtomicInteger slowCalls = new AtomicInteger();
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/api/v1/payments/internal/units/101/debt-status", ex -> {
            calls.incrementAndGet();
            if (slowCalls.getAndDecrement() > 0) {
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
            }
            String k = ex.getRequestHeaders().getFirst("X-Service-Key");
            receivedKey.set(k);
            byte[] body;
            int status;
            if (!KEY.equals(k)) { status = 401; body = "{\"message\":\"No autorizado\"}".getBytes(StandardCharsets.UTF_8); }
            else { status = 200; body = "{\"hasDebt\":true,\"overdueAmount\":300.00,\"overdueFeesCount\":2}".getBytes(StandardCharsets.UTF_8); }
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void stop() { server.stop(0); }

    private String url() { return "http://localhost:" + server.getAddress().getPort(); }

    private static PaymentClient client(String url, String key) {
        return new PaymentClient(url, key, Duration.ofMillis(500), Duration.ofMillis(500));
    }

    @Test
    void readsDebtStatusSendingTheServiceKey() {
        var s = client(url(), KEY).debtStatus(101L);
        assertThat(s.hasDebt()).isTrue();
        assertThat(s.overdueAmount()).isEqualByComparingTo("300.00");
        assertThat(s.overdueFeesCount()).isEqualTo(2);
        assertThat(receivedKey.get()).isEqualTo(KEY);
    }

    @Test
    void wrongServiceKeyIsRejectedByPaymentAndReservationIsBlocked() {
        assertThatThrownBy(() -> client(url(), "clave-incorrecta").debtStatus(101L))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(503);
                    assertThat(e.getMessage()).isEqualTo("No pudimos validar tu estado de pagos. Intenta nuevamente en unos minutos.");
                });
        assertThat(calls.get()).as("una clave rechazada no se reintenta").isEqualTo(1);
    }

    @Test
    void timeoutIsRetriedOnceAndThenSucceeds() {
        slowCalls.set(1); // Payment despertando: la 1a llamada vence por timeout, la 2a responde
        var s = client(url(), KEY).debtStatus(101L);
        assertThat(s.hasDebt()).isTrue();
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void timeoutTwiceIs503WithGenericMessage() {
        slowCalls.set(5);
        assertThatThrownBy(() -> client(url(), KEY).debtStatus(101L))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(503);
                    assertThat(e.getMessage()).isEqualTo(PaymentClient.DEBT_CHECK_UNAVAILABLE);
                });
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void paymentDownIs503() throws Exception {
        int port;
        try (var s = new ServerSocket(0)) { port = s.getLocalPort(); }
        assertThatThrownBy(() -> client("http://localhost:" + port, KEY).debtStatus(101L))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getStatus()).isEqualTo(503));
    }
}
