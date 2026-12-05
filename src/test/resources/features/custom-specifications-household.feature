@household
Feature: Own target values in household mode (Epic #192)

  Scenario: A profile manages own target values and measures them
    Given I have selected a new profile "Anna"
    And a vehicle "bike" exists with body:
      """
      { "name": "Annas Roller", "type": "SCOOTER", "modelYear": 2021, "firstRegistrationDate": "2021-04-01", "currentMileage": 3000 }
      """
    And a custom specification "plug" exists for vehicle "bike" with body:
      """
      { "name": "Zuendkerze", "unit": "mm", "min": 0.6, "max": 0.7 }
      """
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-11-01", "mileageAtPerformed": 3000, "measurements": {
          "customMeasurements": [ { "customSpecificationId": {plug}, "value": 0.9 } ] } }
      """
    Then the response status code is 201
    And the JSON response value at "/measurements/customMeasurements/0/status" equals "OUT_OF_RANGE"
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/custom-specifications/{plug}"
    Then the response status code is 200
    And the JSON response field "archived" equals "true"
    When I have selected a new profile "Ben"
    And a GET request is sent to "/api/v1/vehicles/{bike}/custom-specifications"
    Then the response status code is 404
