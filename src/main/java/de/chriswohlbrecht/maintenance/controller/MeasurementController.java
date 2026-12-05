package de.chriswohlbrecht.maintenance.controller;

import de.chriswohlbrecht.maintenance.api.handler.MeasurementsApi;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationOrderRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.api.model.LatestMeasurementsResponse;
import de.chriswohlbrecht.maintenance.api.model.ShimCalculationRequest;
import de.chriswohlbrecht.maintenance.api.model.ShimCalculationResponse;
import de.chriswohlbrecht.maintenance.api.model.VehicleSpecifications;
import de.chriswohlbrecht.maintenance.component.ICustomSpecificationComponent;
import de.chriswohlbrecht.maintenance.component.IMeasurementComponent;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationDeletion;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class MeasurementController implements MeasurementsApi {

    private final IMeasurementComponent measurementComponent;
    private final ICustomSpecificationComponent customSpecificationComponent;

    @Override
    public ResponseEntity<VehicleSpecifications> getVehicleSpecifications(Long vehicleId) {
        return ResponseEntity.of(measurementComponent.getVehicleSpecifications(vehicleId));
    }

    @Override
    public ResponseEntity<VehicleSpecifications> updateVehicleSpecifications(Long vehicleId,
                                                                             VehicleSpecifications request) {
        return ResponseEntity.of(measurementComponent.updateVehicleSpecifications(vehicleId, request));
    }

    @Override
    public ResponseEntity<LatestMeasurementsResponse> getLatestMeasurements(Long vehicleId) {
        return ResponseEntity.of(measurementComponent.getLatestMeasurements(vehicleId));
    }

    @Override
    public ResponseEntity<ShimCalculationResponse> calculateShims(Long vehicleId, ShimCalculationRequest request) {
        return ResponseEntity.of(measurementComponent.calculateShims(vehicleId, request));
    }

    @Override
    public ResponseEntity<List<CustomSpecificationResponse>> listCustomSpecifications(Long vehicleId,
                                                                                    Boolean includeArchived) {
        return ResponseEntity.of(customSpecificationComponent.listCustomSpecifications(vehicleId,
                Boolean.TRUE.equals(includeArchived)));
    }

    /** 201 for a new target value, 200 if an archived one of the same name was restored. */
    @Override
    public ResponseEntity<CustomSpecificationResponse> createCustomSpecification(Long vehicleId,
                                                                               CustomSpecificationRequest request) {
        return customSpecificationComponent.createCustomSpecification(vehicleId, request)
                .map(saved -> ResponseEntity.status(saved.restored() ? HttpStatus.OK : HttpStatus.CREATED)
                        .body(saved.specification()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @Override
    public ResponseEntity<CustomSpecificationResponse> updateCustomSpecification(Long vehicleId,
                                                                               Long customSpecificationId,
                                                                               CustomSpecificationRequest request) {
        return ResponseEntity.of(customSpecificationComponent.updateCustomSpecification(vehicleId,
                customSpecificationId, request));
    }

    /** 204 if deleted, 200 with the target value if it was archived because it has measurements. */
    @Override
    public ResponseEntity<CustomSpecificationResponse> deleteCustomSpecification(Long vehicleId,
                                                                               Long customSpecificationId) {
        return customSpecificationComponent.deleteCustomSpecification(vehicleId, customSpecificationId)
                .map(MeasurementController::deletionResponse)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @Override
    public ResponseEntity<List<CustomSpecificationResponse>> reorderCustomSpecifications(
            Long vehicleId, CustomSpecificationOrderRequest request) {
        return ResponseEntity.of(customSpecificationComponent.reorderCustomSpecifications(vehicleId,
                new ArrayList<>(request.getIds())));
    }

    @Override
    public ResponseEntity<CustomSpecificationResponse> restoreCustomSpecification(Long vehicleId,
                                                                                Long customSpecificationId) {
        return ResponseEntity.of(customSpecificationComponent.restoreCustomSpecification(vehicleId,
                customSpecificationId));
    }

    private static ResponseEntity<CustomSpecificationResponse> deletionResponse(CustomSpecificationDeletion deletion) {
        return deletion.deleted() ? ResponseEntity.noContent().build() : ResponseEntity.ok(deletion.archived());
    }
}
