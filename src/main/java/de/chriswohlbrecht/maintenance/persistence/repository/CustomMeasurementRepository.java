package de.chriswohlbrecht.maintenance.persistence.repository;

import de.chriswohlbrecht.maintenance.persistence.model.CustomMeasurement;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomMeasurementRepository extends JpaRepository<CustomMeasurement, Long> {

    /** With the target value, which the response needs also outside of a transaction. */
    @EntityGraph(attributePaths = {"specification", "log"})
    List<CustomMeasurement> findAllByLog_Id(Long logId);

    @EntityGraph(attributePaths = {"specification", "log"})
    List<CustomMeasurement> findAllByLog_Vehicle_Id(Long vehicleId);

    boolean existsBySpecification_Id(Long specificationId);

    void deleteAllByLog_Id(Long logId);
}
