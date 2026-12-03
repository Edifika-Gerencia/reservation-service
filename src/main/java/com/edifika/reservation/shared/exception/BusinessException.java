package com.edifika.reservation.shared.exception;

import java.util.Map;

public class BusinessException extends RuntimeException {
    private final int status;
    /** Campos extra para el cuerpo de la respuesta (p. ej. code, overdueAmount). Nunca null. */
    private final Map<String, Object> details;

    public BusinessException(String message) { this(message, 400); }
    public BusinessException(String message, int status) { this(message, status, Map.of()); }
    public BusinessException(String message, int status, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.details = details == null ? Map.of() : details;
    }
    public int getStatus() { return status; }
    public Map<String, Object> getDetails() { return details; }
    public static BusinessException notFound(String message) { return new BusinessException(message, 404); }
    public static BusinessException conflict(String message) { return new BusinessException(message, 409); }
    public static BusinessException forbidden(String message) { return new BusinessException(message, 403); }
}
