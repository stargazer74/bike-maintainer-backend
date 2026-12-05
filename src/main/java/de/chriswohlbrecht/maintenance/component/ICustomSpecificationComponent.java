package de.chriswohlbrecht.maintenance.component;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationDeletion;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationSaved;

import java.util.List;
import java.util.Optional;

/**
 * Own target values of a vehicle beyond the fixed ones (Epic #192). Every method answers empty if the vehicle (or the
 * target value) does not exist or belongs to another user.
 */
public interface ICustomSpecificationComponent {

    /** Most active target values a vehicle may have. */
    int MAX_ACTIVE = 50;

    /** In their order; archived ones only with {@code includeArchived}, behind the active ones. */
    Optional<List<CustomSpecificationResponse>> listCustomSpecifications(Long vehicleId, boolean includeArchived);

    /**
     * Creates a target value at the end of the order, or restores an archived one of the same name with the values of
     * the request.
     *
     * @throws de.chriswohlbrecht.maintenance.exception.ConflictException an active one has the name
     * @throws de.chriswohlbrecht.maintenance.exception.CustomSpecificationLimitException {@link #MAX_ACTIVE} reached
     * @throws de.chriswohlbrecht.maintenance.exception.InvalidMeasurementException invalid limits or blank texts
     * @throws de.chriswohlbrecht.maintenance.exception.InvalidTaskReferenceException task of another vehicle
     */
    Optional<CustomSpecificationSaved> createCustomSpecification(Long vehicleId, CustomSpecificationRequest request);

    /**
     * Replaces all values; an archived target value stays archived.
     *
     * @throws de.chriswohlbrecht.maintenance.exception.ConflictException another target value has the name
     */
    Optional<CustomSpecificationResponse> updateCustomSpecification(Long vehicleId, Long id,
                                                                    CustomSpecificationRequest request);

    /** Deletes a target value without measurements; one with measurements is archived instead. */
    Optional<CustomSpecificationDeletion> deleteCustomSpecification(Long vehicleId, Long id);

    /**
     * @param ids every active target value of the vehicle exactly once, in the new order
     * @throws de.chriswohlbrecht.maintenance.exception.InvalidMeasurementException ids do not match the active ones
     */
    Optional<List<CustomSpecificationResponse>> reorderCustomSpecifications(Long vehicleId, List<Long> ids);

    /**
     * Makes an archived target value active again at the end of the order; an active one stays unchanged.
     *
     * @throws de.chriswohlbrecht.maintenance.exception.CustomSpecificationLimitException {@link #MAX_ACTIVE} reached
     */
    Optional<CustomSpecificationResponse> restoreCustomSpecification(Long vehicleId, Long id);

    /**
     * Import of an export file into a vehicle the caller has just created: like {@link #createCustomSpecification},
     * but an archived target value is stored archived and does not count towards {@link #MAX_ACTIVE}. The file is
     * checked for duplicate names and the limit beforehand.
     */
    CustomSpecificationResponse importCustomSpecification(Long vehicleId, CustomSpecificationRequest request,
                                                          boolean archived);
}
