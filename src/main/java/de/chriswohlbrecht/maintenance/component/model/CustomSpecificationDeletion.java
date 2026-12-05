package de.chriswohlbrecht.maintenance.component.model;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Outcome of deleting an own target value (Epic #192): {@code archived} is {@code null} if it was deleted (204),
 * otherwise the target value that was archived instead because it has measurements (200).
 */
@SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "Only serialised by the controller")
public record CustomSpecificationDeletion(CustomSpecificationResponse archived) {

    @SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "Built once by the component, never changed")
    public CustomSpecificationDeletion {
        // canonical constructor, only here for the annotation
    }

    public boolean deleted() {
        return archived == null;
    }
}
