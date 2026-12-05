package de.chriswohlbrecht.maintenance.component.model;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Result of creating an own target value (Epic #192): {@code restored} is true if an archived one of the same name was
 * made active again instead (200 instead of 201).
 */
@SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "Only serialised by the controller")
public record CustomSpecificationSaved(CustomSpecificationResponse specification, boolean restored) {

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "Built once by the component, never changed")
    public CustomSpecificationSaved {
        // canonical constructor, only here for the annotation
    }
}
