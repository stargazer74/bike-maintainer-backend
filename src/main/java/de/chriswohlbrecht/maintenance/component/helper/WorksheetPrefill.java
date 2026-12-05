package de.chriswohlbrecht.maintenance.component.helper;

import de.chriswohlbrecht.maintenance.persistence.model.VehicleSpecification;
import de.chriswohlbrecht.maintenance.persistence.type.ValveKind;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * What a worksheet is prefilled with (Epic #113): the target values of the vehicle, the shims installed at the last
 * valve clearance measurement and, for the CUSTOM sheet, the own target values in the order to print (Epic #192).
 */
@SuppressFBWarnings(value = "EI_EXPOSE_REP",
        justification = "Target values are only read while the worksheet is rendered, within one request")
public record WorksheetPrefill(VehicleSpecification specification, Map<Valve, BigDecimal> installedShims,
                               List<CustomLine> customLines) {

    /** One valve of the engine: cylinder 1–8, kind, index 1–2. */
    public record Valve(int cylinder, ValveKind kind, int index) {
    }

    /**
     * An own target value as printed: name, unit, limits and the name of its task ({@code null} without one).
     */
    public record CustomLine(long specificationId, String name, String unit, BigDecimal min, BigDecimal max,
                             String taskName) {
    }

    public WorksheetPrefill {
        specification = specification == null ? new VehicleSpecification() : specification;
        installedShims = Map.copyOf(installedShims);
        customLines = List.copyOf(customLines);
    }

    public WorksheetPrefill(VehicleSpecification specification, Map<Valve, BigDecimal> installedShims) {
        this(specification, installedShims, List.of());
    }

    /** Nothing stored: all fields stay empty. */
    public static WorksheetPrefill none() {
        return new WorksheetPrefill(null, Map.of());
    }
}
