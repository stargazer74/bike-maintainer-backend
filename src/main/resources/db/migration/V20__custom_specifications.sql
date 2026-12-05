-- Own target values of a vehicle beyond the fixed ones in vehicle_specification (Epic #192), e.g. spark plug gap or
-- idle speed. A target value with measurements is archived instead of deleted, so the history keeps name, unit and
-- limits. Names are unique per vehicle; the collation ignores case like the component does. Only vehicle data.
CREATE TABLE custom_specification
(
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    vehicle_id BIGINT        NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    unit       VARCHAR(20)   NOT NULL,
    min_value  DECIMAL(8, 3) NULL,
    max_value  DECIMAL(8, 3) NULL,
    task_id    BIGINT        NULL,
    sort_order INT           NOT NULL,
    archived   BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_custom_specification_name UNIQUE (vehicle_id, name),
    CONSTRAINT fk_custom_specification_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicle (id) ON DELETE CASCADE,
    CONSTRAINT fk_custom_specification_task FOREIGN KEY (task_id) REFERENCES maintenance_task (id) ON DELETE SET NULL
) DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- Measured value of an own target value in a maintenance log, at most one per target value and log; deleted together
-- with the log. The status is computed when read.
CREATE TABLE custom_measurement
(
    id                      BIGINT AUTO_INCREMENT PRIMARY KEY,
    log_id                  BIGINT        NOT NULL,
    custom_specification_id BIGINT        NOT NULL,
    measured_value          DECIMAL(8, 3) NOT NULL,
    CONSTRAINT uk_custom_measurement UNIQUE (log_id, custom_specification_id),
    CONSTRAINT fk_custom_measurement_log FOREIGN KEY (log_id) REFERENCES maintenance_log (id) ON DELETE CASCADE,
    CONSTRAINT fk_custom_measurement_specification FOREIGN KEY (custom_specification_id)
        REFERENCES custom_specification (id) ON DELETE CASCADE
);
