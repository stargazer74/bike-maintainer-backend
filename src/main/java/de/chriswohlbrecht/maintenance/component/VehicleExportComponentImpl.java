package de.chriswohlbrecht.maintenance.component;

import de.chriswohlbrecht.maintenance.api.model.CustomMeasurementRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomMeasurementResponse;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.api.model.ExportedCustomMeasurement;
import de.chriswohlbrecht.maintenance.api.model.ExportedCustomSpecification;
import de.chriswohlbrecht.maintenance.api.model.ExportedMaintenanceLog;
import de.chriswohlbrecht.maintenance.api.model.ExportedMaintenanceMaterial;
import de.chriswohlbrecht.maintenance.api.model.ExportedMaintenanceTask;
import de.chriswohlbrecht.maintenance.api.model.ExportedVehicle;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceLogRequest;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceLogResponse;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceMaterialRequest;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceMeasurementsRequest;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceMeasurementsResponse;
import de.chriswohlbrecht.maintenance.api.model.MaintenanceTaskResponse;
import de.chriswohlbrecht.maintenance.api.model.VehicleExport;
import de.chriswohlbrecht.maintenance.api.model.VehicleResponse;
import de.chriswohlbrecht.maintenance.api.model.VehicleSpecifications;
import de.chriswohlbrecht.maintenance.component.helper.VehicleFileNames;
import de.chriswohlbrecht.maintenance.component.model.VehicleExportFile;
import de.chriswohlbrecht.maintenance.exception.ImportFormatUnsupportedException;
import de.chriswohlbrecht.maintenance.exception.ImportInvalidException;
import de.chriswohlbrecht.maintenance.exception.InvalidMaintenanceIntervalException;
import de.chriswohlbrecht.maintenance.exception.InvalidMaterialException;
import de.chriswohlbrecht.maintenance.exception.InvalidMeasurementException;
import de.chriswohlbrecht.maintenance.exception.InvalidTaskReferenceException;
import de.chriswohlbrecht.maintenance.mapper.VehicleExportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Export and import of a vehicle (Epic #82). The import goes through the normal components, so the same rules apply
 * as for single requests; it runs in one transaction, so a problem anywhere creates nothing.
 */
@Component
@RequiredArgsConstructor
public class VehicleExportComponentImpl implements IVehicleExportComponent {

    private static final String TASK_REF_PREFIX = "t";
    private static final String CUSTOM_REF_PREFIX = "c";

    private final IVehicleComponent vehicleComponent;
    private final IMaintenanceTaskComponent maintenanceTaskComponent;
    private final IMaintenanceLogComponent maintenanceLogComponent;
    private final IMeasurementComponent measurementComponent;
    private final ICustomSpecificationComponent customSpecificationComponent;
    private final VehicleExportMapper vehicleExportMapper;
    private final Environment environment;
    private final Clock clock;
    private final IAccessComponent accessComponent;

    @Override
    @Transactional(readOnly = true)
    public Optional<VehicleExportFile> exportVehicle(Long vehicleId) {
        return vehicleComponent.getVehicle(vehicleId).map(vehicle -> {
            List<MaintenanceTaskResponse> tasks = maintenanceTaskComponent.listMaintenanceTasks(vehicleId)
                    .orElseThrow().stream()
                    .sorted(Comparator.comparing(MaintenanceTaskResponse::getId))
                    .toList();
            Map<Long, String> refs = new HashMap<>();
            Map<Long, Set<String>> createdRefsByLog = new HashMap<>();
            List<ExportedMaintenanceTask> exportedTasks = new ArrayList<>();
            for (MaintenanceTaskResponse task : tasks) {
                String ref = TASK_REF_PREFIX + (exportedTasks.size() + 1);
                refs.put(task.getId(), ref);
                if (task.getCreatedByLogId() != null) {
                    createdRefsByLog.computeIfAbsent(task.getCreatedByLogId(), logId -> new LinkedHashSet<>()).add(ref);
                }
                exportedTasks.add(vehicleExportMapper.toExportedTask(task).ref(ref));
            }
            Map<Long, String> customRefs = new HashMap<>();
            List<ExportedCustomSpecification> exportedCustoms = new ArrayList<>();
            for (CustomSpecificationResponse custom : customSpecificationComponent
                    .listCustomSpecifications(vehicleId, true).orElseThrow()) {
                String ref = CUSTOM_REF_PREFIX + (exportedCustoms.size() + 1);
                customRefs.put(custom.getId(), ref);
                exportedCustoms.add(vehicleExportMapper.toExportedCustomSpecification(custom)
                        .ref(ref)
                        .taskRef(custom.getTaskId() == null ? null : refs.get(custom.getTaskId())));
            }
            List<ExportedMaintenanceLog> exportedLogs = maintenanceLogComponent.listMaintenanceLogs(vehicleId)
                    .orElseThrow().stream()
                    .sorted(Comparator.comparing(MaintenanceLogResponse::getPerformedAt)
                            .thenComparing(MaintenanceLogResponse::getId))
                    .map(log -> toExportedLog(log, refs, createdRefsByLog.get(log.getId()), customRefs))
                    .toList();

            ExportedVehicle exportedVehicle = vehicleExportMapper.toExportedVehicle(vehicle)
                    .specifications(storedSpecifications(vehicleId))
                    .customSpecifications(exportedCustoms.isEmpty() ? null : exportedCustoms)
                    .maintenanceTasks(exportedTasks)
                    .maintenanceLogs(exportedLogs);
            VehicleExport file = new VehicleExport()
                    .formatVersion(ImportFormatUnsupportedException.SUPPORTED_VERSION)
                    .exportedAt(OffsetDateTime.now(clock))
                    .appVersion(environment.getProperty("info.app.version"))
                    .vehicle(exportedVehicle);
            String fileName = VehicleFileNames.fileName("vehicle", vehicle.getName(), LocalDate.now(clock), "json");
            return new VehicleExportFile(fileName, file);
        });
    }

    @Override
    @Transactional
    public VehicleResponse importVehicle(VehicleExport file) {
        accessComponent.requireWriteAccess();
        if (!Integer.valueOf(ImportFormatUnsupportedException.SUPPORTED_VERSION).equals(file.getFormatVersion())) {
            throw new ImportFormatUnsupportedException(file.getFormatVersion());
        }
        ExportedVehicle vehicle = file.getVehicle();
        List<ExportedMaintenanceTask> tasks = orEmpty(vehicle.getMaintenanceTasks());
        List<ExportedMaintenanceLog> logs = orEmpty(vehicle.getMaintenanceLogs());
        List<ExportedCustomSpecification> customs = orEmpty(vehicle.getCustomSpecifications());
        checkReferences(tasks, logs);
        checkCustomReferences(tasks, customs, logs);

        VehicleResponse created = vehicleComponent.createVehicle(vehicleExportMapper.toVehicleRequest(vehicle));
        Long vehicleId = created.getId();
        if (vehicle.getSpecifications() != null) {
            at("vehicle.specifications",
                    () -> measurementComponent.updateVehicleSpecifications(vehicleId, vehicle.getSpecifications()));
        }
        Map<String, Long> taskIds = new HashMap<>();
        for (int i = 0; i < tasks.size(); i++) {
            ExportedMaintenanceTask task = tasks.get(i);
            Long taskId = at("vehicle.maintenanceTasks[" + i + "]", () -> maintenanceTaskComponent
                    .createMaintenanceTask(vehicleId, vehicleExportMapper.toTaskRequest(task), task.getTemplateKey())
                    .orElseThrow()
                    .getId());
            taskIds.put(task.getRef(), taskId);
        }
        Map<String, Long> customIds = new HashMap<>();
        for (int i = 0; i < customs.size(); i++) {
            ExportedCustomSpecification custom = customs.get(i);
            Long customId = at("vehicle.customSpecifications[" + i + "]", () -> customSpecificationComponent
                    .importCustomSpecification(vehicleId, vehicleExportMapper.toCustomSpecificationRequest(custom)
                                    .taskId(custom.getTaskRef() == null ? null : taskIds.get(custom.getTaskRef())),
                            Boolean.TRUE.equals(custom.getArchived()))
                    .getId());
            customIds.put(custom.getRef(), customId);
        }
        for (int i = 0; i < logs.size(); i++) {
            ExportedMaintenanceLog log = logs.get(i);
            MaintenanceLogRequest request = toLogRequest(log, taskIds, customIds);
            Set<Long> createdTaskIds = new LinkedHashSet<>();
            orEmpty(log.getCreatedTaskRefs()).forEach(ref -> createdTaskIds.add(taskIds.get(ref)));
            at("vehicle.maintenanceLogs[" + i + "]", () -> maintenanceLogComponent
                    .createMaintenanceLog(vehicleId, request, log.getCurrency(), createdTaskIds));
        }
        return created;
    }

    /** {@code null} if no target value is stored, so the file does not carry an empty object. */
    private VehicleSpecifications storedSpecifications(Long vehicleId) {
        return measurementComponent.getVehicleSpecifications(vehicleId)
                .filter(specifications -> !specifications.equals(new VehicleSpecifications()))
                .orElse(null);
    }

    /** {@code createdTaskRefs} is {@code null} for a log without further work, so the file does not carry an empty list. */
    private ExportedMaintenanceLog toExportedLog(MaintenanceLogResponse log, Map<Long, String> refs,
                                                 Set<String> createdTaskRefs, Map<Long, String> customRefs) {
        Set<String> performedTaskRefs = new LinkedHashSet<>();
        orEmpty(log.getPerformedTaskIds()).stream().sorted().map(refs::get).forEach(performedTaskRefs::add);
        List<ExportedMaintenanceMaterial> materials = orEmpty(log.getMaterials()).stream()
                .map(material -> vehicleExportMapper.toExportedMaterial(material)
                        .taskRef(material.getTaskId() == null ? null : refs.get(material.getTaskId())))
                .toList();
        ExportedMaintenanceLog exported = vehicleExportMapper.toExportedLog(log)
                .performedTaskRefs(performedTaskRefs)
                .createdTaskRefs(createdTaskRefs)
                .materials(materials);
        MaintenanceMeasurementsResponse logMeasurements = log.getMeasurements();
        List<CustomMeasurementResponse> customs = logMeasurements == null
                ? List.of()
                : orEmpty(logMeasurements.getCustomMeasurements());
        if (!customs.isEmpty()) {
            exported.customMeasurements(customs.stream()
                    .map(custom -> new ExportedCustomMeasurement(customRefs.get(custom.getCustomSpecificationId()),
                            custom.getValue()))
                    .toList());
        } else {
            exported.customMeasurements(null);
        }
        // A log with only own measured values carries no empty template object.
        if (new MaintenanceMeasurementsRequest().equals(exported.getMeasurements())) {
            exported.measurements(null);
        }
        return exported;
    }

    private MaintenanceLogRequest toLogRequest(ExportedMaintenanceLog log, Map<String, Long> taskIds,
                                               Map<String, Long> customIds) {
        Set<Long> performedTaskIds = new LinkedHashSet<>();
        orEmpty(log.getPerformedTaskRefs()).forEach(ref -> performedTaskIds.add(taskIds.get(ref)));
        List<MaintenanceMaterialRequest> materials = orEmpty(log.getMaterials()).stream()
                .map(material -> vehicleExportMapper.toMaterialRequest(material)
                        .taskId(material.getTaskRef() == null ? null : taskIds.get(material.getTaskRef())))
                .toList();
        MaintenanceLogRequest request = vehicleExportMapper.toLogRequest(log)
                .performedTaskIds(performedTaskIds)
                .materials(materials);
        List<ExportedCustomMeasurement> customs = orEmpty(log.getCustomMeasurements());
        if (!customs.isEmpty()) {
            MaintenanceMeasurementsRequest given = request.getMeasurements();
            MaintenanceMeasurementsRequest measurements = given == null ? new MaintenanceMeasurementsRequest() : given;
            request.measurements(measurements.customMeasurements(customs.stream()
                    .map(custom -> new CustomMeasurementRequest(customIds.get(custom.getCustomSpecificationRef()),
                            custom.getValue()))
                    .toList()));
        }
        return request;
    }

    /**
     * Own target values and their measured values, all problems at once: every {@code ref} and name only once, at most
     * {@link ICustomSpecificationComponent#MAX_ACTIVE} active ones, known task refs, logs refer to known target values,
     * each at most once, and never by database ID.
     */
    private static void checkCustomReferences(List<ExportedMaintenanceTask> tasks,
                                              List<ExportedCustomSpecification> customs,
                                              List<ExportedMaintenanceLog> logs) {
        List<String> problems = new ArrayList<>();
        Set<String> taskRefs = new HashSet<>();
        tasks.forEach(task -> taskRefs.add(task.getRef()));
        Set<String> refs = new HashSet<>();
        Set<String> names = new HashSet<>();
        long active = 0;
        for (int i = 0; i < customs.size(); i++) {
            ExportedCustomSpecification custom = customs.get(i);
            String location = "vehicle.customSpecifications[" + i + "]";
            if (!refs.add(custom.getRef())) {
                problems.add(location + ".ref: duplicate ref \"" + custom.getRef() + "\"");
            }
            if (!names.add(custom.getName().strip().toLowerCase(Locale.ROOT))) {
                problems.add(location + ".name: duplicate name \"" + custom.getName() + "\"");
            }
            if (custom.getTaskRef() != null && !taskRefs.contains(custom.getTaskRef())) {
                problems.add(location + ".taskRef: unknown task ref \"" + custom.getTaskRef() + "\"");
            }
            if (!Boolean.TRUE.equals(custom.getArchived())) {
                active++;
            }
        }
        if (active > ICustomSpecificationComponent.MAX_ACTIVE) {
            problems.add("vehicle.customSpecifications: more than " + ICustomSpecificationComponent.MAX_ACTIVE
                    + " active target values");
        }
        for (int i = 0; i < logs.size(); i++) {
            ExportedMaintenanceLog log = logs.get(i);
            String location = "vehicle.maintenanceLogs[" + i + "]";
            MaintenanceMeasurementsRequest measurements = log.getMeasurements();
            if (measurements != null && measurements.getCustomMeasurements().isPresent()) {
                problems.add(location + ".measurements.customMeasurements: not allowed in a file, use customMeasurements");
            }
            Set<String> measured = new HashSet<>();
            for (ExportedCustomMeasurement custom : orEmpty(log.getCustomMeasurements())) {
                String ref = custom.getCustomSpecificationRef();
                if (!refs.contains(ref)) {
                    problems.add(location + ".customMeasurements: unknown target value ref \"" + ref + "\"");
                } else if (!measured.add(ref)) {
                    problems.add(location + ".customMeasurements: target value \"" + ref + "\" is listed twice");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ImportInvalidException(problems);
        }
    }

    /**
     * The references inside the file, all problems at once: every {@code ref} only once, logs refer to known tasks,
     * a material only to a task its log performed, further work only to a one-time task its log performed and no
     * other log created.
     */
    private static void checkReferences(List<ExportedMaintenanceTask> tasks, List<ExportedMaintenanceLog> logs) {
        List<String> problems = new ArrayList<>();
        Set<String> refs = new HashSet<>();
        Set<String> oneTimeRefs = new HashSet<>();
        for (int i = 0; i < tasks.size(); i++) {
            if (!refs.add(tasks.get(i).getRef())) {
                problems.add("vehicle.maintenanceTasks[" + i + "].ref: duplicate ref \"" + tasks.get(i).getRef() + "\"");
            }
            if (Boolean.TRUE.equals(tasks.get(i).getOneTime())) {
                oneTimeRefs.add(tasks.get(i).getRef());
            }
        }
        Set<String> createdRefs = new HashSet<>();
        for (int i = 0; i < logs.size(); i++) {
            ExportedMaintenanceLog log = logs.get(i);
            Set<String> performed = orEmpty(log.getPerformedTaskRefs());
            for (String ref : performed) {
                if (!refs.contains(ref)) {
                    problems.add("vehicle.maintenanceLogs[" + i + "].performedTaskRefs: unknown task ref \"" + ref + "\"");
                }
            }
            for (String ref : orEmpty(log.getCreatedTaskRefs())) {
                String location = "vehicle.maintenanceLogs[" + i + "].createdTaskRefs: task \"" + ref + "\" ";
                if (!performed.contains(ref)) {
                    problems.add(location + "is not performed by this log");
                } else if (!oneTimeRefs.contains(ref)) {
                    problems.add(location + "is not a one-time task");
                } else if (!createdRefs.add(ref)) {
                    problems.add(location + "is already created by another log");
                }
            }
            List<ExportedMaintenanceMaterial> materials = orEmpty(log.getMaterials());
            for (int m = 0; m < materials.size(); m++) {
                String taskRef = materials.get(m).getTaskRef();
                if (taskRef != null && !performed.contains(taskRef)) {
                    problems.add("vehicle.maintenanceLogs[" + i + "].materials[" + m
                            + "].taskRef: task \"" + taskRef + "\" is not performed by this log");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ImportInvalidException(problems);
        }
    }

    /** Runs a step of the import; a rule it breaks is reported with the location in the file. */
    private static <T> T at(String location, Supplier<T> step) {
        try {
            return step.get();
        } catch (InvalidMaintenanceIntervalException | InvalidMaterialException | InvalidMeasurementException
                 | InvalidTaskReferenceException e) {
            throw new ImportInvalidException(List.of(location + ": " + e.getMessage()));
        }
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static <T> Set<T> orEmpty(Set<T> set) {
        return set == null ? Set.of() : set;
    }
}
