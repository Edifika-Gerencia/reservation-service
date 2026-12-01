package com.edifika.reservation.shared.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.edifika.reservation.shared.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

/** Cliente del microservicio Residential. Reenvia el token del usuario que hace la peticion. */
@Component
public class ResidentialClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Unit(Long idUnit, Long idBuilding, Integer unitNumber, Integer floor,
                       Double participationPercentage, Double distributionPercentage, String status) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UserUnit(Long idUserUnit, Long idUnit, Long idBuilding, Integer unitNumber, Long idUser,
                           String status, String relationType) {}

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record Building(Long idBuilding, boolean premium) {}

    private final RestClient client;

    public ResidentialClient(@Value("${services.residential.url}") String url) {
        this.client = RestClient.builder().baseUrl(url).build();
    }

    private String auth() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes s) return s.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
        return null;
    }

    private <T> T get(String uri, ParameterizedTypeReference<T> type) {
        try {
            return client.get().uri(uri).header(HttpHeaders.AUTHORIZATION, auth()).retrieve().body(type);
        } catch (Exception e) {
            throw new BusinessException("No se pudo consultar el servicio de edificios: " + e.getMessage(), 502);
        }
    }

    /** Edificios visibles para el usuario (el administrador: solo los suyos). */
    public List<Building> myBuildings() {
        return get("/api/v1/residential/buildings", new ParameterizedTypeReference<List<Building>>() {});
    }

    /** Departamentos activos del usuario autenticado. */
    public List<UserUnit> myUnits() {
        return get("/api/v1/residential/my-units", new ParameterizedTypeReference<List<UserUnit>>() {});
    }

    /** Departamentos de un edificio (admin, o residente del edificio). */
    public List<Unit> unitsByBuilding(Long buildingId) {
        return get("/api/v1/residential/buildings/" + buildingId + "/units", new ParameterizedTypeReference<List<Unit>>() {});
    }

    /** Todos los departamentos (solo admin). */
    public List<Unit> allUnits() {
        return get("/api/v1/residential/units", new ParameterizedTypeReference<List<Unit>>() {});
    }

    public List<UserUnit> residentsByBuilding(Long buildingId) {
        return get("/api/v1/residential/buildings/" + buildingId + "/residents", new ParameterizedTypeReference<List<UserUnit>>() {});
    }
}
