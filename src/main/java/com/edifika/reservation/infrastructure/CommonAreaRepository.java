package com.edifika.reservation.infrastructure;

import com.edifika.reservation.domain.CommonArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CommonAreaRepository extends JpaRepository<CommonArea, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from CommonArea a where a.id = :id")
    java.util.Optional<CommonArea> findForUpdate(Long id);

    List<CommonArea> findByBuildingIdIn(java.util.Collection<Long> ids);
    List<CommonArea> findByBuildingId(Long buildingId);
    boolean existsByBuildingIdAndNameIgnoreCase(Long buildingId, String name);
}
