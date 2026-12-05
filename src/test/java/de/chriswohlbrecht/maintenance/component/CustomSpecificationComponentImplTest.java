package de.chriswohlbrecht.maintenance.component;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationRequest;
import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationDeletion;
import de.chriswohlbrecht.maintenance.component.model.CustomSpecificationSaved;
import de.chriswohlbrecht.maintenance.exception.ConflictException;
import de.chriswohlbrecht.maintenance.exception.CustomSpecificationLimitException;
import de.chriswohlbrecht.maintenance.exception.InvalidMeasurementException;
import de.chriswohlbrecht.maintenance.exception.InvalidTaskReferenceException;
import de.chriswohlbrecht.maintenance.exception.SubscriptionRequiredException;
import de.chriswohlbrecht.maintenance.mapper.CustomSpecificationMapperImpl;
import de.chriswohlbrecht.maintenance.persistence.model.CustomSpecification;
import de.chriswohlbrecht.maintenance.persistence.model.MaintenanceTask;
import de.chriswohlbrecht.maintenance.persistence.model.Vehicle;
import de.chriswohlbrecht.maintenance.persistence.repository.CustomMeasurementRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.CustomSpecificationRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.MaintenanceTaskRepository;
import de.chriswohlbrecht.maintenance.persistence.repository.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomSpecificationComponentImplTest {

    private static final Long USER_ID = 99L;
    private static final Long VEHICLE_ID = 7L;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private CustomSpecificationRepository customSpecificationRepository;

    @Mock
    private CustomMeasurementRepository customMeasurementRepository;

    @Mock
    private MaintenanceTaskRepository maintenanceTaskRepository;

    @Mock
    private IAccessComponent accessComponent;

    @Mock
    private ICurrentUserComponent currentUserComponent;

    private CustomSpecificationComponentImpl component;

    private final Vehicle vehicle = Vehicle.builder().id(VEHICLE_ID).build();

    /** What the repository holds; {@code findAll...} answers it sorted like the database. */
    private final List<CustomSpecification> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        component = new CustomSpecificationComponentImpl(vehicleRepository, customSpecificationRepository,
                customMeasurementRepository, maintenanceTaskRepository, new CustomSpecificationMapperImpl(),
                accessComponent, currentUserComponent);
        lenient().when(currentUserComponent.getCurrentUserId()).thenReturn(USER_ID);
        lenient().when(vehicleRepository.findByIdAndUser_Id(VEHICLE_ID, USER_ID)).thenReturn(Optional.of(vehicle));
        lenient().when(customSpecificationRepository.findAllByVehicle_IdOrderByArchivedAscSortOrderAscIdAsc(VEHICLE_ID))
                .thenAnswer(invocation -> stored.stream()
                        .sorted((a, b) -> a.isArchived() != b.isArchived()
                                ? Boolean.compare(a.isArchived(), b.isArchived())
                                : a.getSortOrder() != b.getSortOrder()
                                        ? Integer.compare(a.getSortOrder(), b.getSortOrder())
                                        : Long.compare(a.getId(), b.getId()))
                        .toList());
        lenient().when(customSpecificationRepository.save(any(CustomSpecification.class))).thenAnswer(invocation -> {
            CustomSpecification specification = invocation.getArgument(0);
            if (specification.getId() == null) {
                specification.setId(100L + stored.size());
                stored.add(specification);
            }
            return specification;
        });
        lenient().when(customSpecificationRepository.countByVehicle_IdAndArchivedFalse(VEHICLE_ID))
                .thenAnswer(invocation -> stored.stream().filter(s -> !s.isArchived()).count());
    }

    @Test
    void listCustomSpecifications_ofAnUnknownVehicle_isEmpty() {
        when(vehicleRepository.findByIdAndUser_Id(VEHICLE_ID, USER_ID)).thenReturn(Optional.empty());

        assertThat(component.listCustomSpecifications(VEHICLE_ID, true)).isEmpty();
    }

    @Test
    void listCustomSpecifications_leavesArchivedOnesOutUnlessAsked() {
        store(1L, "Zuendkerze", 0, false);
        store(2L, "Leerlauf", 1, true);

        assertThat(component.listCustomSpecifications(VEHICLE_ID, false).orElseThrow())
                .extracting(CustomSpecificationResponse::getName).containsExactly("Zuendkerze");
        assertThat(component.listCustomSpecifications(VEHICLE_ID, true).orElseThrow())
                .extracting(CustomSpecificationResponse::getName).containsExactly("Zuendkerze", "Leerlauf");
    }

    @Test
    void createCustomSpecification_stripsTextsAndAddsItAtTheEnd() {
        store(1L, "Leerlauf", 0, false);
        store(2L, "Alt", 1, true);

        CustomSpecificationSaved saved = component.createCustomSpecification(VEHICLE_ID,
                request("  Zuendkerze ", " mm ").min(new BigDecimal("0.6")).max(new BigDecimal("0.7"))).orElseThrow();

        assertThat(saved.restored()).isFalse();
        assertThat(saved.specification().getName()).isEqualTo("Zuendkerze");
        assertThat(saved.specification().getUnit()).isEqualTo("mm");
        assertThat(stored).extracting(CustomSpecification::getName, CustomSpecification::getSortOrder)
                .containsExactlyInAnyOrder(tuple("Leerlauf", 0), tuple("Zuendkerze", 1), tuple("Alt", 2));
    }

    @Test
    void createCustomSpecification_withTheNameOfAnArchivedOne_restoresIt() {
        CustomSpecification archived = store(1L, "Zuendkerze", 0, true);

        CustomSpecificationSaved saved = component.createCustomSpecification(VEHICLE_ID,
                request("zuendKERZE", "mm").min(BigDecimal.ONE)).orElseThrow();

        assertThat(saved.restored()).isTrue();
        assertThat(saved.specification().getId()).isEqualTo(1L);
        assertThat(archived.isArchived()).isFalse();
        assertThat(archived.getName()).isEqualTo("zuendKERZE");
        assertThat(archived.getMin()).isEqualByComparingTo("1");
    }

    @Test
    void createCustomSpecification_withTheNameOfAnActiveOne_isAConflict() {
        store(1L, "Zuendkerze", 0, false);

        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("ZUENDKERZE", "mm").min(BigDecimal.ONE)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createCustomSpecification_beyondTheLimit_isRejected() {
        for (int i = 0; i < ICustomSpecificationComponent.MAX_ACTIVE; i++) {
            store((long) i + 1, "Wert " + i, i, false);
        }

        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "mm").min(BigDecimal.ONE)))
                .isInstanceOf(CustomSpecificationLimitException.class);
    }

    @Test
    void createCustomSpecification_withoutWriteAccess_isRejectedBeforeAnythingElse() {
        doThrow(new SubscriptionRequiredException()).when(accessComponent).requireWriteAccess();

        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "mm").min(BigDecimal.ONE)))
                .isInstanceOf(SubscriptionRequiredException.class);
        verify(customSpecificationRepository, never()).save(any());
    }

    @Test
    void createCustomSpecification_ofAnUnknownVehicle_isEmpty() {
        when(vehicleRepository.findByIdAndUser_Id(VEHICLE_ID, USER_ID)).thenReturn(Optional.empty());

        assertThat(component.createCustomSpecification(VEHICLE_ID, request("Neu", "mm").min(BigDecimal.ONE)))
                .isEmpty();
    }

    @Test
    void createCustomSpecification_rejectsInvalidValues() {
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID, request("Neu", "mm")))
                .isInstanceOf(InvalidMeasurementException.class).hasMessageContaining("min or max");
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "mm").min(BigDecimal.TEN).max(BigDecimal.ONE)))
                .isInstanceOf(InvalidMeasurementException.class).hasMessageContaining("greater");
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "mm").max(new BigDecimal("1.0001"))))
                .isInstanceOf(InvalidMeasurementException.class).hasMessageContaining("decimal");
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "  ").min(BigDecimal.ONE)))
                .isInstanceOf(InvalidMeasurementException.class).hasMessageContaining("unit");
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request(null, "mm").min(BigDecimal.ONE)))
                .isInstanceOf(InvalidMeasurementException.class).hasMessageContaining("name");
    }

    @Test
    void createCustomSpecification_acceptsOnlyTasksOfTheVehicle() {
        when(maintenanceTaskRepository.findByIdAndVehicle_Id(5L, VEHICLE_ID))
                .thenReturn(Optional.of(MaintenanceTask.builder().id(5L).build()));
        when(maintenanceTaskRepository.findByIdAndVehicle_Id(6L, VEHICLE_ID)).thenReturn(Optional.empty());

        CustomSpecificationSaved saved = component.createCustomSpecification(VEHICLE_ID,
                request("Neu", "mm").min(BigDecimal.ONE).taskId(5L)).orElseThrow();

        assertThat(saved.specification().getTaskId()).isEqualTo(5L);
        assertThatThrownBy(() -> component.createCustomSpecification(VEHICLE_ID,
                request("Anders", "mm").min(BigDecimal.ONE).taskId(6L)))
                .isInstanceOf(InvalidTaskReferenceException.class);
    }

    @Test
    void updateCustomSpecification_keepsItsOwnNameButNotTheNameOfAnother() {
        CustomSpecification plug = store(1L, "Zuendkerze", 0, false);
        store(2L, "Alt", 1, true);
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.of(plug));

        CustomSpecificationResponse updated = component.updateCustomSpecification(VEHICLE_ID, 1L,
                request("ZUENDKERZE", "mm").max(BigDecimal.TEN)).orElseThrow();

        assertThat(updated.getName()).isEqualTo("ZUENDKERZE");
        assertThat(updated.getMin()).isNull();
        assertThatThrownBy(() -> component.updateCustomSpecification(VEHICLE_ID, 1L,
                request("alt", "mm").max(BigDecimal.TEN)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void updateCustomSpecification_ofAnUnknownTargetValue_isEmpty() {
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.empty());

        assertThat(component.updateCustomSpecification(VEHICLE_ID, 1L, request("Neu", "mm").min(BigDecimal.ONE)))
                .isEmpty();
    }

    @Test
    void deleteCustomSpecification_withoutMeasurements_deletesIt() {
        CustomSpecification plug = store(1L, "Zuendkerze", 0, false);
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.of(plug));
        when(customMeasurementRepository.existsBySpecification_Id(1L)).thenReturn(false);

        CustomSpecificationDeletion deletion = component.deleteCustomSpecification(VEHICLE_ID, 1L).orElseThrow();

        assertThat(deletion.deleted()).isTrue();
        verify(customSpecificationRepository).delete(plug);
        verify(accessComponent, never()).requireWriteAccess();
    }

    @Test
    void deleteCustomSpecification_withMeasurements_archivesItBehindTheActiveOnes() {
        CustomSpecification plug = store(1L, "Zuendkerze", 0, false);
        CustomSpecification idle = store(2L, "Leerlauf", 1, false);
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.of(plug));
        when(customMeasurementRepository.existsBySpecification_Id(1L)).thenReturn(true);

        CustomSpecificationDeletion deletion = component.deleteCustomSpecification(VEHICLE_ID, 1L).orElseThrow();

        assertThat(deletion.deleted()).isFalse();
        assertThat(deletion.archived().getArchived()).isTrue();
        assertThat(plug.getSortOrder()).isEqualTo(1);
        assertThat(idle.getSortOrder()).isZero();
        verify(customSpecificationRepository, never()).delete(any());
    }

    @Test
    void deleteCustomSpecification_ofAnArchivedOne_changesNothing() {
        CustomSpecification plug = store(1L, "Zuendkerze", 0, true);
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.of(plug));

        CustomSpecificationDeletion deletion = component.deleteCustomSpecification(VEHICLE_ID, 1L).orElseThrow();

        assertThat(deletion.archived().getArchived()).isTrue();
        verify(customMeasurementRepository, never()).existsBySpecification_Id(any());
    }

    @Test
    void reorderCustomSpecifications_setsTheNewOrderOfTheActiveOnes() {
        CustomSpecification a = store(1L, "A", 0, false);
        CustomSpecification b = store(2L, "B", 1, false);
        CustomSpecification old = store(3L, "Alt", 2, true);

        List<CustomSpecificationResponse> result = component.reorderCustomSpecifications(VEHICLE_ID, List.of(2L, 1L))
                .orElseThrow();

        assertThat(result).extracting(CustomSpecificationResponse::getName).containsExactly("B", "A");
        assertThat(b.getSortOrder()).isZero();
        assertThat(a.getSortOrder()).isEqualTo(1);
        assertThat(old.getSortOrder()).isEqualTo(2);
    }

    @Test
    void reorderCustomSpecifications_withMissingUnknownOrArchivedIds_isRejected() {
        store(1L, "A", 0, false);
        store(2L, "B", 1, false);
        store(3L, "Alt", 2, true);

        assertThatThrownBy(() -> component.reorderCustomSpecifications(VEHICLE_ID, List.of(1L)))
                .isInstanceOf(InvalidMeasurementException.class);
        assertThatThrownBy(() -> component.reorderCustomSpecifications(VEHICLE_ID, List.of(1L, 3L)))
                .isInstanceOf(InvalidMeasurementException.class);
        assertThatThrownBy(() -> component.reorderCustomSpecifications(VEHICLE_ID, List.of(1L, 2L, 3L)))
                .isInstanceOf(InvalidMeasurementException.class);
    }

    @Test
    void restoreCustomSpecification_activatesAnArchivedOneAtTheEnd() {
        store(1L, "A", 0, false);
        CustomSpecification old = store(2L, "Alt", 1, true);
        when(customSpecificationRepository.findByIdAndVehicle_Id(2L, VEHICLE_ID)).thenReturn(Optional.of(old));

        CustomSpecificationResponse restored = component.restoreCustomSpecification(VEHICLE_ID, 2L).orElseThrow();

        assertThat(restored.getArchived()).isFalse();
        assertThat(old.getSortOrder()).isEqualTo(1);
    }

    @Test
    void restoreCustomSpecification_ofAnActiveOne_changesNothing() {
        CustomSpecification a = store(1L, "A", 0, false);
        when(customSpecificationRepository.findByIdAndVehicle_Id(1L, VEHICLE_ID)).thenReturn(Optional.of(a));

        assertThat(component.restoreCustomSpecification(VEHICLE_ID, 1L).orElseThrow().getArchived()).isFalse();
        verify(customSpecificationRepository, never()).countByVehicle_IdAndArchivedFalse(any());
    }

    @Test
    void restoreCustomSpecification_beyondTheLimit_isRejected() {
        for (int i = 0; i < ICustomSpecificationComponent.MAX_ACTIVE; i++) {
            store((long) i + 1, "Wert " + i, i, false);
        }
        CustomSpecification old = store(99L, "Alt", 50, true);
        when(customSpecificationRepository.findByIdAndVehicle_Id(99L, VEHICLE_ID)).thenReturn(Optional.of(old));

        assertThatThrownBy(() -> component.restoreCustomSpecification(VEHICLE_ID, 99L))
                .isInstanceOf(CustomSpecificationLimitException.class);
    }

    @Test
    void importCustomSpecification_storesArchivedOnesArchivedWithoutTheLimit() {
        for (int i = 0; i < ICustomSpecificationComponent.MAX_ACTIVE; i++) {
            store((long) i + 1, "Wert " + i, i, false);
        }

        CustomSpecificationResponse imported = component.importCustomSpecification(VEHICLE_ID,
                request("Alt", "mm").min(BigDecimal.ONE), true);

        assertThat(imported.getArchived()).isTrue();
        assertThat(imported.getSortOrder()).isEqualTo(ICustomSpecificationComponent.MAX_ACTIVE);
    }

    private CustomSpecification store(Long id, String name, int sortOrder, boolean archived) {
        CustomSpecification specification = CustomSpecification.builder()
                .id(id)
                .vehicle(vehicle)
                .name(name)
                .unit("mm")
                .min(BigDecimal.ONE)
                .sortOrder(sortOrder)
                .archived(archived)
                .build();
        stored.add(specification);
        return specification;
    }

    private static CustomSpecificationRequest request(String name, String unit) {
        return new CustomSpecificationRequest().name(name).unit(unit);
    }
}
