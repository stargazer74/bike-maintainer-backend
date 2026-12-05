package de.chriswohlbrecht.maintenance.component;

import de.chriswohlbrecht.maintenance.api.model.AccessStatus;
import de.chriswohlbrecht.maintenance.api.model.WorksheetTemplate;
import de.chriswohlbrecht.maintenance.component.helper.ValveLayout;
import de.chriswohlbrecht.maintenance.component.helper.WorksheetPdfHelper;
import de.chriswohlbrecht.maintenance.component.helper.WorksheetPrefill;
import de.chriswohlbrecht.maintenance.component.helper.WorksheetTemplates;
import de.chriswohlbrecht.maintenance.component.model.Access;
import de.chriswohlbrecht.maintenance.component.model.Worksheet;
import de.chriswohlbrecht.maintenance.exception.InvalidWorksheetRequestException;
import de.chriswohlbrecht.maintenance.persistence.model.CustomSpecification;
import de.chriswohlbrecht.maintenance.persistence.model.MaintenanceLog;
import de.chriswohlbrecht.maintenance.persistence.model.MaintenanceTask;
import de.chriswohlbrecht.maintenance.persistence.model.MeasurementValve;
import de.chriswohlbrecht.maintenance.persistence.model.Vehicle;
import de.chriswohlbrecht.maintenance.persistence.model.VehicleSpecification;
import de.chriswohlbrecht.maintenance.persistence.repository.CustomSpecificationRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.MaintenanceTaskRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.MeasurementValveRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.VehicleRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.VehicleSpecificationRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorksheetComponentImpl implements IWorksheetComponent {

    private static final Comparator<MaintenanceLog> LATEST = Comparator
            .comparing(MaintenanceLog::getPerformedAt)
            .thenComparing(MaintenanceLog::getId);

    private final VehicleRepository vehicleRepository;
    private final VehicleSpecificationRepository vehicleSpecificationRepository;
    private final MeasurementValveRepository measurementValveRepository;
    private final CustomSpecificationRepository customSpecificationRepository;
    private final MaintenanceTaskRepository maintenanceTaskRepository;
    private final ICurrentUserComponent currentUserComponent;
    private final IUserLocaleComponent userLocaleComponent;
    private final WorksheetPdfHelper worksheetPdfHelper;
    private final Clock clock;
    private final MeterRegistry meterRegistry;
    private final IAccessComponent accessComponent;

    @Override
    public Optional<List<WorksheetTemplate>> listWorksheetTemplates(Long vehicleId) {
        return findOwnVehicle(vehicleId).map(vehicle -> WorksheetTemplates.availableFor(vehicle.getType()).stream()
                .filter(template -> template != WorksheetTemplate.CUSTOM
                        || customSpecificationRepository.countByVehicle_IdAndArchivedFalse(vehicleId) > 0)
                .toList());
    }

    @Override
    public Optional<Worksheet> generateWorksheet(Long vehicleId, WorksheetTemplate template, Integer cylinders,
                                                 Integer valvesPerCylinder) {
        // The vehicle is the user's own, so this is also the access of its owner – computed once, not twice.
        Access access = accessComponent.requireWriteAccess();
        return findOwnVehicle(vehicleId).map(vehicle -> {
            if (!WorksheetTemplates.isAvailable(template, vehicle.getType())) {
                throw new InvalidWorksheetRequestException("Worksheet " + template + " is not available for "
                        + vehicle.getType());
            }
            ValveLayout layout = valveLayout(template, cylinders, valvesPerCylinder);
            WorksheetPrefill prefill = prefill(vehicle, template);
            if (template == WorksheetTemplate.CUSTOM && prefill.customLines().isEmpty()) {
                throw new InvalidWorksheetRequestException("The vehicle has no own target values");
            }
            LocalDate today = LocalDate.now(clock);
            Locale locale = userLocaleComponent.localeOf(vehicle.getUser());
            // During the trial the sheet can be printed and filled in, but the app does not take over its values.
            boolean demo = access.status() == AccessStatus.TRIAL;
            return new Worksheet(worksheetPdfHelper.fileName(vehicle, template, today, locale),
                    timedGeneration(() -> worksheetPdfHelper.generate(vehicle, template, layout, prefill, today,
                            locale, demo)));
        });
    }

    /** Range checks (1–8, 2–4) are done by the bean validation of the API. */
    private static ValveLayout valveLayout(WorksheetTemplate template, Integer cylinders, Integer valvesPerCylinder) {
        if (template != WorksheetTemplate.VALVE_CLEARANCE) {
            if (cylinders != null || valvesPerCylinder != null) {
                throw new InvalidWorksheetRequestException("Valve parameters are only allowed for VALVE_CLEARANCE");
            }
            return null;
        }
        if (cylinders == null || valvesPerCylinder == null) {
            throw new InvalidWorksheetRequestException("cylinders and valvesPerCylinder are required");
        }
        return new ValveLayout(cylinders, valvesPerCylinder);
    }

    /** Target values of the vehicle and, for the valve clearance, the shims installed at the last measurement. */
    private WorksheetPrefill prefill(Vehicle vehicle, WorksheetTemplate template) {
        VehicleSpecification specification = vehicleSpecificationRepository.findById(vehicle.getId()).orElse(null);
        Map<WorksheetPrefill.Valve, BigDecimal> shims = new HashMap<>();
        if (template == WorksheetTemplate.VALVE_CLEARANCE) {
            Map<MaintenanceLog, List<MeasurementValve>> valvesByLog = measurementValveRepository
                    .findAllByLog_Vehicle_Id(vehicle.getId()).stream()
                    .collect(Collectors.groupingBy(MeasurementValve::getLog));
            valvesByLog.keySet().stream()
                    .max(LATEST)
                    .ifPresent(log -> valvesByLog.get(log).forEach(valve -> {
                        BigDecimal installed = valve.getShimNew() != null ? valve.getShimNew() : valve.getShimOld();
                        if (installed != null) {
                            shims.put(new WorksheetPrefill.Valve(valve.getCylinder(), valve.getValve(),
                                    valve.getValveIndex()), installed);
                        }
                    }));
        }
        List<WorksheetPrefill.CustomLine> customLines = template == WorksheetTemplate.CUSTOM
                ? customLines(vehicle.getId())
                : List.of();
        return new WorksheetPrefill(specification, shims, customLines);
    }

    /**
     * The active own target values in their order, those of the same task next to each other: each group where its
     * first target value stands. Archived ones are not measured any more, so they are left out.
     */
    private List<WorksheetPrefill.CustomLine> customLines(Long vehicleId) {
        List<CustomSpecification> active = customSpecificationRepository
                .findAllByVehicle_IdOrderByArchivedAscSortOrderAscIdAsc(vehicleId).stream()
                .filter(specification -> !specification.isArchived())
                .toList();
        Set<Long> taskIds = active.stream()
                .map(CustomSpecification::getTaskId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> taskNames = maintenanceTaskRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(MaintenanceTask::getId, MaintenanceTask::getName));
        Map<Optional<Long>, List<CustomSpecification>> byTask = active.stream()
                .collect(Collectors.groupingBy(specification -> Optional.ofNullable(specification.getTaskId()),
                        LinkedHashMap::new, Collectors.toList()));
        return byTask.values().stream()
                .flatMap(List::stream)
                .map(specification -> new WorksheetPrefill.CustomLine(specification.getId(), specification.getName(),
                        specification.getUnit(), specification.getMin(), specification.getMax(),
                        specification.getTaskId() == null ? null : taskNames.get(specification.getTaskId())))
                .toList();
    }

    private Optional<Vehicle> findOwnVehicle(Long vehicleId) {
        return vehicleRepository.findByIdAndUser_Id(vehicleId, currentUserComponent.getCurrentUserId());
    }

    /** Times the PDF generation like checklist and report ({@code bm.report.generated}, type {@code worksheet}). */
    private byte[] timedGeneration(Supplier<byte[]> generation) {
        Timer.Sample sample = Timer.start(meterRegistry);
        String result = "failure";
        try {
            byte[] content = generation.get();
            result = "success";
            return content;
        } finally {
            sample.stop(meterRegistry.timer("bm.report.generated", "type", "worksheet", "result", result));
        }
    }
}
