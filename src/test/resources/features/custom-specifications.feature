Feature: Own target values and their measured values (Epic #192)

  Background:
    Given I am logged in as "rider@example.org"
    And a vehicle "bike" exists with body:
      """
      { "name": "Tourer", "type": "MOTORCYCLE", "modelYear": 2022, "firstRegistrationDate": "2022-01-01", "currentMileage": 20000 }
      """

  Scenario: Target values with a range, only a minimum or only a maximum are created in order
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "  Zuendkerze Elektrodenabstand ", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    Then the response status code is 201
    And the JSON response field "name" equals "Zuendkerze Elektrodenabstand"
    And the JSON response field "sortOrder" equals "0"
    And the JSON response field "archived" equals "false"
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "Frostschutz", "unit": "°C", "max": -25 }
      """
    Then the response status code is 201
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "Leerlaufdrehzahl", "unit": "U/min", "min": 1100 }
      """
    Then the response status code is 201
    When a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications"
    Then the response status code is 200
    And the JSON response array has 3 elements
    And the JSON response value at "/1/name" equals "Frostschutz"
    And the JSON response value at "/1/max" equals "-25"
    And the JSON response has no value at "/1/min"
    And the JSON response value at "/2/sortOrder" equals "2"

  Scenario Outline: Invalid target values are rejected
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      <body>
      """
    Then the response status code is 400

    Examples:
      | body                                                       |
      | { "name": "Ohne Grenzen", "unit": "mm" }                   |
      | { "name": "Verdreht", "unit": "mm", "min": 2, "max": 1 }   |
      | { "name": "Zu genau", "unit": "mm", "min": 0.1234 }        |
      | { "name": "   ", "unit": "mm", "min": 1 }                  |
      | { "name": "Ohne Einheit", "min": 1 }                       |
      | { "name": "Fremde Aufgabe", "unit": "mm", "min": 1, "taskId": 999999 } |

  Scenario: Names are unique per vehicle, case ignored
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a custom specification "idle" exists for vehicle "bike" with body:
      """
      { "name": "Leerlauf", "unit": "U/min", "min": 1100, "max": 1300 }
      """
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "ZUENDKERZE", "unit": "mm", "min": 0.5 }
      """
    Then the response status code is 409
    When a PUT request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{idle}" with body:
      """
      { "name": "zuendkerze", "unit": "mm", "min": 0.5 }
      """
    Then the response status code is 409
    When a PUT request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{idle}" with body:
      """
      { "name": "Leerlaufdrehzahl", "unit": "U/min", "min": 1000, "max": 1200 }
      """
    Then the response status code is 200
    And the JSON response field "name" equals "Leerlaufdrehzahl"
    And the JSON response field "max" equals "1200"

  Scenario: Measured values are saved with the log and checked against the target values
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a custom specification "frost" exists for vehicle "bike" with body:
      """
      { "name": "Frostschutz", "unit": "°C", "max": -25 }
      """
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {frost}, "value": -20 },
                                  { "customSpecificationId": {plug}, "value": 0.7 } ] } }
      """
    Then the response status code is 201
    And the JSON response value at "/measurements/customMeasurements/0/name" equals "Zuendkerze"
    And the JSON response value at "/measurements/customMeasurements/0/status" equals "OK"
    And the JSON response value at "/measurements/customMeasurements/0/unit" equals "mm"
    And the JSON response value at "/measurements/customMeasurements/1/value" equals "-20"
    And the JSON response value at "/measurements/customMeasurements/1/status" equals "OUT_OF_RANGE"
    And the JSON response has no value at "/measurements/brakes"

  Scenario: Updating a log keeps the own measured values unless the list is sent
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a maintenance log "check" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "brakes": { "padFront": 3.0 }, "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.65 } ] } }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{check}" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": { "tires": { "treadFront": 3.5 } } }
      """
    Then the response status code is 200
    And the JSON response has no value at "/measurements/brakes"
    And the JSON response value at "/measurements/customMeasurements/0/value" equals "0.65"
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{check}" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "tires": { "treadFront": 3.5 }, "customMeasurements": [ ] } }
      """
    Then the response status code is 200
    And the JSON response has no value at "/measurements/customMeasurements"
    And the JSON response value at "/measurements/tires/treadFront" equals "3.5"

  Scenario Outline: Invalid measured values are rejected and nothing is saved
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a vehicle "other" exists with body:
      """
      { "name": "Zweitrad", "type": "MOTORCYCLE", "modelYear": 2020, "firstRegistrationDate": "2020-01-01", "currentMileage": 100 }
      """
    And a custom specification "foreign" exists for vehicle "other" with body:
      """
      { "name": "Fremd", "unit": "mm", "min": 1 }
      """
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": { "customMeasurements": <customs> } }
      """
    Then the response status code is 400
    And the vehicle "bike" has 0 maintenance logs

    Examples:
      | customs                                                                                                |
      | [ { "customSpecificationId": {plug}, "value": 0.6 }, { "customSpecificationId": {plug}, "value": 0.7 } ] |
      | [ { "customSpecificationId": {foreign}, "value": 1 } ]                                                 |
      | [ { "customSpecificationId": {plug}, "value": 0.6543 } ]                                               |
      | [ { "customSpecificationId": {plug} } ]                                                                |

  Scenario: A target value without measurements is deleted, one with measurements is archived and can be restored
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a custom specification "idle" exists for vehicle "bike" with body:
      """
      { "name": "Leerlauf", "unit": "U/min", "min": 1100 }
      """
    And a custom specification "oil" exists for vehicle "bike" with body:
      """
      { "name": "Oelmenge", "unit": "l", "min": 3.5, "max": 4 }
      """
    And a maintenance log "check" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.8 } ] } }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{idle}"
    Then the response status code is 204
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}"
    Then the response status code is 200
    And the JSON response field "archived" equals "true"
    And the JSON response field "sortOrder" equals "1"
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}"
    Then the response status code is 200
    When a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications"
    Then the JSON response array has 1 element
    And the JSON response value at "/0/name" equals "Oelmenge"
    And the JSON response value at "/0/sortOrder" equals "0"
    When a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications?includeArchived=true"
    Then the JSON response array has 2 elements
    And the JSON response value at "/1/name" equals "Zuendkerze"
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{check}"
    Then the JSON response value at "/measurements/customMeasurements/0/archived" equals "true"
    And the JSON response value at "/measurements/customMeasurements/0/status" equals "OUT_OF_RANGE"
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}/restore" with body:
      """
      { }
      """
    Then the response status code is 200
    And the JSON response field "archived" equals "false"
    And the JSON response field "sortOrder" equals "1"

  Scenario: Creating a target value with the name of an archived one restores it with the new values
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a maintenance log "check" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.8 } ] } }
      """
    And a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}"
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "zuendkerze", "unit": "mm", "min": 0.7, "max": 0.9 }
      """
    Then the response status code is 200
    And the JSON response field "id" equals "{plug}"
    And the JSON response field "archived" equals "false"
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{check}"
    Then the JSON response value at "/measurements/customMeasurements/0/status" equals "OK"

  Scenario: The order of the active target values is changed as a whole
    Given a custom specification "a" exists for vehicle "bike" with body:
      """
      { "name": "A", "unit": "mm", "min": 1 }
      """
    And a custom specification "b" exists for vehicle "bike" with body:
      """
      { "name": "B", "unit": "mm", "min": 1 }
      """
    And a custom specification "c" exists for vehicle "bike" with body:
      """
      { "name": "C", "unit": "mm", "min": 1 }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/custom-specifications/order" with body:
      """
      { "ids": [ {c}, {a}, {b} ] }
      """
    Then the response status code is 200
    And the JSON response value at "/0/name" equals "C"
    And the JSON response value at "/2/name" equals "B"
    When a PUT request is sent to "/api/v1/vehicles/{bike}/custom-specifications/order" with body:
      """
      { "ids": [ {c}, {a} ] }
      """
    Then the response status code is 400

  Scenario: The latest measured value of every active target value is offered for the next measurement
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And a custom specification "idle" exists for vehicle "bike" with body:
      """
      { "name": "Leerlauf", "unit": "U/min", "min": 1100 }
      """
    And a maintenance log "newer" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 20000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.65 } ] } }
      """
    And a maintenance log "older" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-05-01", "mileageAtPerformed": 18000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.75 },
                                  { "customSpecificationId": {idle}, "value": 1200 } ] } }
      """
    When a GET request is sent to "/api/v1/vehicles/{bike}/measurements/latest"
    Then the response status code is 200
    And the JSON response value at "/measurements/customMeasurements/0/value" equals "0.65"
    And the JSON response value at "/sources/customMeasurements/0/logId" equals "{newer}"
    And the JSON response value at "/measurements/customMeasurements/1/value" equals "1200"
    And the JSON response value at "/sources/customMeasurements/1/performedAt" equals "2026-05-01"
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{idle}"
    And a GET request is sent to "/api/v1/vehicles/{bike}/measurements/latest"
    Then the JSON response has no value at "/measurements/customMeasurements/1"

  Scenario: At most 50 active target values per vehicle
    Given the vehicle "bike" has 50 custom specifications
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications" with body:
      """
      { "name": "Nummer 51", "unit": "mm", "min": 1 }
      """
    Then the response status code is 409
    And the JSON response field "code" equals "CUSTOM_SPECIFICATION_LIMIT"

  Scenario: Deleting the task removes only the link
    Given a maintenance task "plugs" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerzen pruefen", "intervalKm": 6000 }
      """
    And a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7, "taskId": {plugs} }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-tasks/{plugs}"
    Then the response status code is 204
    When a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications"
    Then the JSON response value at "/0/name" equals "Zuendkerze"
    And the JSON response has no value at "/0/taskId"

  Scenario: Target values of other users are not found
    Given a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    And I am logged in as "other@example.org"
    When a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications"
    Then the response status code is 404
    When a PUT request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}" with body:
      """
      { "name": "Gekapert", "unit": "mm", "min": 1 }
      """
    Then the response status code is 404
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}"
    Then the response status code is 404
    When a POST request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}/restore" with body:
      """
      { }
      """
    Then the response status code is 404
