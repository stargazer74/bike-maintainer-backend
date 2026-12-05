package de.chriswohlbrecht.maintenance.persistence.repository;

import de.chriswohlbrecht.maintenance.persistence.model.CustomSpecification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomSpecificationRepository extends JpaRepository<CustomSpecification, Long> {

    /** Active ones first, each group in its order. */
    List<CustomSpecification> findAllByVehicle_IdOrderByArchivedAscSortOrderAscIdAsc(Long vehicleId);

    Optional<CustomSpecification> findByIdAndVehicle_Id(Long id, Long vehicleId);

    long countByVehicle_IdAndArchivedFalse(Long vehicleId);
}
