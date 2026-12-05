package de.chriswohlbrecht.maintenance.mapper;

import de.chriswohlbrecht.maintenance.api.model.CustomSpecificationResponse;
import de.chriswohlbrecht.maintenance.persistence.model.CustomSpecification;
import org.mapstruct.Mapper;

/** Own target values (Epic #192); requests are applied by the component, which cleans the texts. */
@Mapper(componentModel = "spring")
public interface CustomSpecificationMapper {

    CustomSpecificationResponse toResponse(CustomSpecification specification);
}
