package de.chriswohlbrecht.maintenance.component;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationDeletion;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationSaved;
import de.chriswohlbrecht.maintenance.exception.ConflictException;
import de.chriswohlbrecht.maintenance.exception.CustomSpecificationLimitException;
import de.chriswohlbrecht.maintenance.exception.InvalidMeasurementException;
import de.chriswohlbrecht.maintenance.exception.InvalidTaskReferenceException;
import de.chriswohlbrecht.maintenance.mapper.CustomSpecificationMapper;
import de.chriswohlbrecht.maintenance.persistence.model.CustomSpecification;
import de.chriswohlbrecht.maintenance.persistence.model.Vehicle;
import de.chriswohlbrecht.maintenance.persistence.repository.CustomMeasurementRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.CustomSpecificationRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.MaintenanceTaskRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class CustomSpecificationComponentImpl implements ICustomSpecificationComponent {

    private static final int MAX_SCALE = 3;

    private final VehicleRepository vehicleRepository;
    private final CustomSpecificationRepository customSpecificationRepository;
    private final CustomMeasurementRepository customMeasurementRepository;
    private final MaintenanceTaskRepository maintenanceTaskRepository;
    private final CustomSpecificationMapper customSpecificationMapper;
    private final IAccessComponent accessComponent;
    private final ICurrentUserComponent currentUserComponent;

    @Override
    @Transactional(readOnly = true)
    public Optional<List<CustomSpecificationResponse>> listCustomSpecifications(Long vehicleId,
                                                                               boolean includeArchived) {
        return findOwnVehicle(vehicleId).map(vehicle -> ordered(vehicleId).stream()
                .filter(specification -> includeArchived || !specification.isArchived())
                .map(customSpecificationMapper::toResponse)
                .toList());
    }

    @Override
    @Transactional
    public Optional<CustomSpecificationSaved> createCustomSpecification(Long vehicleId,
                                                                        CustomSpecificationRequest request) {
        accessComponent.requireWriteAccess();
        return findOwnVehicle(vehicleId).map(vehicle -> {
            String name = text(request.getName(), "name");
            Optional<CustomSpecification> sameName = withName(vehicleId, name, null);
            if (sameName.isPresent() && !sameName.get().isArchived()) {
                throw new ConflictException("A target value named \"" + name + "\" already exists");
            }
            requireBelowLimit(vehicleId);
            CustomSpecification specification = sameName.orElseGet(() -> CustomSpecification.builder()
                    .vehicle(vehicle)
                    .build());
            apply(specification, request, vehicleId);
            specification.setArchived(false);
            moveToEnd(specification);
            CustomSpecification saved = customSpecificationRepository.save(specification);
            renumber(vehicleId);
            return new CustomSpecificationSaved(customSpecificationMapper.toResponse(saved), sameName.isPresent());
        });
    }

    @Override
    @Transactional
    public Optional<CustomSpecificationResponse> updateCustomSpecification(Long vehicleId, Long id,
                                                                           CustomSpecificationRequest request) {
        accessComponent.requireWriteAccess();
        return findOwn(vehicleId, id).map(specification -> {
            String name = text(request.getName(), "name");
            if (withName(vehicleId, name, specification.getId()).isPresent()) {
                throw new ConflictException("A target value named \"" + name + "\" already exists");
            }
            apply(specification, request, vehicleId);
            return customSpecificationMapper.toResponse(customSpecificationRepository.save(specification));
        });
    }

    /** No write access needed: deleting stays possible for a read-only account. */
    @Override
    @Transactional
    public Optional<CustomSpecificationDeletion> deleteCustomSpecification(Long vehicleId, Long id) {
        return findOwn(vehicleId, id).map(specification -> {
            if (specification.isArchived()) {
                return new CustomSpecificationDeletion(customSpecificationMapper.toResponse(specification));
            }
            if (!customMeasurementRepository.existsBySpecification_Id(specification.getId())) {
                customSpecificationRepository.delete(specification);
                customSpecificationRepository.flush();
                renumber(vehicleId);
                return new CustomSpecificationDeletion(null);
            }
            specification.setArchived(true);
            moveToEnd(specification);
            renumber(vehicleId);
            return new CustomSpecificationDeletion(customSpecificationMapper.toResponse(specification));
        });
    }

    @Override
    @Transactional
    public Optional<List<CustomSpecificationResponse>> reorderCustomSpecifications(Long vehicleId, List<Long> ids) {
        accessComponent.requireWriteAccess();
        return findOwnVehicle(vehicleId).map(vehicle -> {
            Map<Long, CustomSpecification> active = ordered(vehicleId).stream()
                    .filter(specification -> !specification.isArchived())
                    .collect(Collectors.toMap(CustomSpecification::getId, Function.identity()));
            if (ids.size() != active.size() || !active.keySet().equals(new HashSet<>(ids))) {
                throw new InvalidMeasurementException("ids must list every active target value exactly once");
            }
            for (int i = 0; i < ids.size(); i++) {
                active.get(ids.get(i)).setSortOrder(i);
            }
            renumber(vehicleId);
            return ordered(vehicleId).stream()
                    .filter(specification -> !specification.isArchived())
                    .map(customSpecificationMapper::toResponse)
                    .toList();
        });
    }

    @Override
    @Transactional
    public Optional<CustomSpecificationResponse> restoreCustomSpecification(Long vehicleId, Long id) {
        accessComponent.requireWriteAccess();
        return findOwn(vehicleId, id).map(specification -> {
            if (specification.isArchived()) {
                requireBelowLimit(vehicleId);
                specification.setArchived(false);
                moveToEnd(specification);
                renumber(vehicleId);
            }
            return customSpecificationMapper.toResponse(specification);
        });
    }

    @Override
    @Transactional
    public CustomSpecificationResponse importCustomSpecification(Long vehicleId, CustomSpecificationRequest request,
                                                                 boolean archived) {
        Vehicle vehicle = findOwnVehicle(vehicleId).orElseThrow();
        CustomSpecification specification = CustomSpecification.builder()
                .vehicle(vehicle)
                .archived(archived)
                .build();
        apply(specification, request, vehicleId);
        moveToEnd(specification);
        CustomSpecification saved = customSpecificationRepository.save(specification);
        renumber(vehicleId);
        return customSpecificationMapper.toResponse(saved);
    }

    private void apply(CustomSpecification specification, CustomSpecificationRequest request, Long vehicleId) {
        BigDecimal min = request.getMin();
        BigDecimal max = request.getMax();
        if (min == null && max == null) {
            throw new InvalidMeasurementException("min or max is required");
        }
        requireScale(min, "min");
        requireScale(max, "max");
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new InvalidMeasurementException("min must not be greater than max");
        }
        Long taskId = request.getTaskId();
        if (taskId != null && maintenanceTaskRepository.findByIdAndVehicle_Id(taskId, vehicleId).isEmpty()) {
            throw new InvalidTaskReferenceException("Task " + taskId + " does not belong to the vehicle");
        }
        specification.setName(text(request.getName(), "name"));
        specification.setUnit(text(request.getUnit(), "unit"));
        specification.setMin(min);
        specification.setMax(max);
        specification.setTaskId(taskId);
    }

    private void requireBelowLimit(Long vehicleId) {
        if (customSpecificationRepository.countByVehicle_IdAndArchivedFalse(vehicleId) >= MAX_ACTIVE) {
            throw new CustomSpecificationLimitException("A vehicle has at most " + MAX_ACTIVE
                    + " active target values");
        }
    }

    /** Another target value of the vehicle with this name, case ignored like the database collation. */
    private Optional<CustomSpecification> withName(Long vehicleId, String name, Long exceptId) {
        String key = name.toLowerCase(Locale.ROOT);
        return ordered(vehicleId).stream()
                .filter(specification -> !specification.getId().equals(exceptId))
                .filter(specification -> specification.getName().toLowerCase(Locale.ROOT).equals(key))
                .findFirst();
    }

    /** Behind every other target value of its group until {@link #renumber} closes the gaps. */
    private static void moveToEnd(CustomSpecification specification) {
        specification.setSortOrder(Integer.MAX_VALUE);
    }

    /** Sort orders 0, 1, 2, ... without gaps: active ones first, then the archived ones. */
    private void renumber(Long vehicleId) {
        List<CustomSpecification> specifications = ordered(vehicleId);
        for (int i = 0; i < specifications.size(); i++) {
            specifications.get(i).setSortOrder(i);
        }
    }

    private List<CustomSpecification> ordered(Long vehicleId) {
        return customSpecificationRepository.findAllByVehicle_IdOrderByArchivedAscSortOrderAscIdAsc(vehicleId);
    }

    private static void requireScale(BigDecimal value, String field) {
        if (value != null && value.stripTrailingZeros().scale() > MAX_SCALE) {
            throw new InvalidMeasurementException(field + " must not have more than " + MAX_SCALE
                    + " decimal places");
        }
    }

    /** Without surrounding blanks; blank is invalid. */
    private static String text(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new InvalidMeasurementException(field + " must not be blank");
        }
        return value.strip();
    }

    private Optional<CustomSpecification> findOwn(Long vehicleId, Long id) {
        return findOwnVehicle(vehicleId)
                .flatMap(vehicle -> customSpecificationRepository.findByIdAndVehicle_Id(id, vehicleId));
    }

    /** Vehicles of other users are treated like non-existent ones (404), so foreign ids cannot be probed. */
    private Optional<Vehicle> findOwnVehicle(Long vehicleId) {
        return vehicleRepository.findByIdAndUser_Id(vehicleId, currentUserComponent.getCurrentUserId());
    }
}
