Feature: Maintenance log management

  Background:
    Given I am logged in as "rider@example.org"
    And a vehicle "bike" exists with body:
      """
      { "name": "Adventure Bike", "type": "MOTORCYCLE", "modelYear": 2022, "firstRegistrationDate": "2022-01-01", "currentMileage": 8000 }
      """
    And a maintenance task "oilChange" exists for vehicle "bike" with body:
      """
      { "name": "Oil change", "intervalKm": 5000 }
      """

  Scenario: Create a maintenance log without performed tasks
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-01-15",
        "mileageAtPerformed": 8200,
        "notes": "Routine check"
      }
      """
    Then the response status code is 201
    And the JSON response field "mileageAtPerformed" equals "8200"
    And the JSON response field "vehicleId" equals "{bike}"

  Scenario: Create a maintenance log with performed tasks
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-02-01",
        "mileageAtPerformed": 8500,
        "performedTaskIds": [{oilChange}]
      }
      """
    Then the response status code is 201
    And the JSON response array field "performedTaskIds" contains "{oilChange}"

  Scenario: Reject creating a maintenance log with an unknown task id
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-02-01",
        "mileageAtPerformed": 8500,
        "performedTaskIds": [999999]
      }
      """
    Then the response status code is 400

  Scenario: Reject creating a maintenance log for an unknown vehicle
    When a POST request is sent to "/api/v1/vehicles/999999/maintenance-logs" with body:
      """
      { "performedAt": "2026-02-01", "mileageAtPerformed": 100 }
      """
    Then the response status code is 404

  Scenario: Reject creating a maintenance log with negative mileage
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-02-01", "mileageAtPerformed": -5 }
      """
    Then the response status code is 400

  Scenario: Retrieve an existing maintenance log
    Given a maintenance log "service" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-01", "mileageAtPerformed": 8100 }
      """
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}"
    Then the response status code is 200
    And the JSON response field "mileageAtPerformed" equals "8100"

  Scenario: Retrieve a maintenance log that does not exist
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/999999"
    Then the response status code is 404

  Scenario: List maintenance logs of a vehicle
    Given a maintenance log "listed" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-01", "mileageAtPerformed": 8100, "notes": "Listed log entry" }
      """
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs"
    Then the response status code is 200
    And the response body contains "Listed log entry"

  Scenario: Update an existing maintenance log
    Given a maintenance log "toUpdate" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-01", "mileageAtPerformed": 8100 }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{toUpdate}" with body:
      """
      { "performedAt": "2026-01-02", "mileageAtPerformed": 8150, "notes": "Updated" }
      """
    Then the response status code is 200
    And the JSON response field "mileageAtPerformed" equals "8150"
    And the JSON response field "notes" equals "Updated"

  Scenario: Delete an existing maintenance log
    Given a maintenance log "toDelete" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-01", "mileageAtPerformed": 8100 }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{toDelete}"
    Then the response status code is 204
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{toDelete}"
    Then the response status code is 404

  Scenario: Delete a maintenance log that does not exist
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/999999"
    Then the response status code is 404

  Scenario: A log with a higher mileage raises the vehicle's mileage
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 9000 }
      """
    Then the response status code is 201
    When a GET request is sent to "/api/v1/vehicles/{bike}"
    Then the JSON response field "currentMileage" equals "9000"

  Scenario: A log with a lower mileage leaves the vehicle's mileage as it is
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2025-06-01", "mileageAtPerformed": 6500 }
      """
    Then the response status code is 201
    When a GET request is sent to "/api/v1/vehicles/{bike}"
    Then the JSON response field "currentMileage" equals "8000"

  Scenario: Editing a log raises the vehicle's mileage, lowering the log again does not lower it
    Given a maintenance log "edited" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 7900 }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{edited}" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 9500 }
      """
    Then the response status code is 200
    When a GET request is sent to "/api/v1/vehicles/{bike}"
    Then the JSON response field "currentMileage" equals "9500"
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{edited}" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 7900 }
      """
    Then the response status code is 200
    When a GET request is sent to "/api/v1/vehicles/{bike}"
    Then the JSON response field "currentMileage" equals "9500"

  Scenario: Deleting a log does not lower the vehicle's mileage
    Given a maintenance log "highest" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 9200 }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{highest}"
    Then the response status code is 204
    When a GET request is sent to "/api/v1/vehicles/{bike}"
    Then the JSON response field "currentMileage" equals "9200"

  Scenario: New work without an interval becomes a one-time task done by the log
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-03-01",
        "mileageAtPerformed": 8600,
        "performedTaskIds": [{oilChange}],
        "newTasks": [ { "name": "Bremsleitung getauscht", "description": "Stahlflex vorne" } ]
      }
      """
    Then the response status code is 201
    And the JSON response array field "performedTaskIds" contains "{oilChange}"
    And the vehicle "bike" has 2 maintenance tasks
    And the vehicle "bike" has the maintenance tasks:
      | name                  | description     | oneTime | status | lastServiceMileage |
      | Bremsleitung getauscht | Stahlflex vorne | true    | DONE   | 8600               |
      | Oil change            |                 | false   | OK     | 8600               |

  Scenario: New work with an interval becomes a recurring task, the log counts as its first performance
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-03-01",
        "mileageAtPerformed": 8000,
        "newTasks": [
          { "name": "Kette reinigen", "intervalKm": 5000 },
          { "name": "Spiegel ersetzt" }
        ]
      }
      """
    Then the response status code is 201
    And the vehicle "bike" has the maintenance tasks:
      | name            | oneTime | intervalKm | lastServiceMileage | kmRemaining | status |
      | Kette reinigen  | false   | 5000       | 8000               | 5000        | OK     |
      | Spiegel ersetzt | true    |            | 8000               |             | DONE   |

  Scenario: Editing a log can add new work as well
    Given a maintenance log "service" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "performedTaskIds": [{oilChange}] }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}" with body:
      """
      {
        "performedAt": "2026-03-01",
        "mileageAtPerformed": 8600,
        "performedTaskIds": [{oilChange}],
        "newTasks": [ { "name": "Spiegel ersetzt" } ]
      }
      """
    Then the response status code is 200
    And the vehicle "bike" has the maintenance tasks:
      | name            | status |
      | Spiegel ersetzt | DONE   |

  Scenario Outline: An invalid request saves neither the log nor any new task
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, <fields> }
      """
    Then the response status code is 400
    And the vehicle "bike" has 1 maintenance task
    And the vehicle "bike" has 0 maintenance logs

    Examples:
      | fields                                                                                  |
      | "performedTaskIds": [999999], "newTasks": [ { "name": "Spiegel ersetzt" } ]             |
      | "newTasks": [ { "name": "Spiegel ersetzt" }, { "name": "" } ]                           |
      | "newTasks": [ { "name": "Spiegel ersetzt" }, { "name": "Kette", "intervalKm": 0 } ]     |
      | "newTasks": [ { "name": "Spiegel ersetzt", "description": "" } ]                        |

  Scenario: New work without an interval remembers the log that created it
    Given a maintenance log "repair" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "performedTaskIds": [{oilChange}],
        "newTasks": [ { "name": "Spiegel ersetzt" }, { "name": "Kette reinigen", "intervalKm": 1000 } ] }
      """
    Then the vehicle "bike" has the maintenance tasks:
      | name            | createdByLogId |
      | Spiegel ersetzt | {repair}       |
      | Kette reinigen  |                |
      | Oil change      |                |

  Scenario: Deleting the log deletes its further work, but no planned or recurring task (backend#127)
    Given a maintenance task "planned" exists for vehicle "bike" with body:
      """
      { "name": "Lenkkopflager tauschen", "oneTime": true }
      """
    And a maintenance log "repair" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "performedTaskIds": [{oilChange}, {planned}],
        "newTasks": [ { "name": "Spiegel ersetzt" }, { "name": "Kette reinigen", "intervalKm": 1000 } ],
        "materials": [ { "name": "Spiegel", "quantity": 1, "unit": "PIECE", "price": 25 } ] }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{repair}"
    Then the response status code is 204
    And the vehicle "bike" has 3 maintenance tasks
    And the vehicle "bike" has the maintenance tasks:
      | name                   | oneTime | lastServiceMileage |
      | Oil change             | false   |                    |
      | Lenkkopflager tauschen | true    |                    |
      | Kette reinigen         | false   |                    |

  Scenario: Removing further work from a log deletes it (backend#127)
    Given a maintenance log "repair" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "performedTaskIds": [{oilChange}],
        "newTasks": [ { "name": "Spiegel ersetzt" } ] }
      """
    And the vehicle "bike" has 2 maintenance tasks
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{repair}" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "performedTaskIds": [{oilChange}] }
      """
    Then the response status code is 200
    And the JSON response value at "/performedTaskIds/0" equals "{oilChange}"
    And the JSON response has no value at "/performedTaskIds/1"
    And the vehicle "bike" has 1 maintenance task

  Scenario: New work for another user's vehicle answers 404
    Given I am logged in as "bob@example.org"
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-03-01", "mileageAtPerformed": 8600, "newTasks": [ { "name": "Fremd" } ] }
      """
    Then the response status code is 404

  Scenario: Create a maintenance log with materials and labor cost
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-04-01",
        "mileageAtPerformed": 8700,
        "performedTaskIds": [{oilChange}],
        "laborCost": 30,
        "materials": [
          { "name": "Oelfilter", "partNumber": "HF-204", "quantity": 1, "unit": "PIECE", "price": 12.50, "taskId": {oilChange} },
          { "name": "Motoroel", "quantity": 3.5, "unit": "LITER", "price": 7.25 }
        ]
      }
      """
    Then the response status code is 201
    And the JSON response field "totalCost" equals "49.75"
    And the JSON response field "currency" equals "EUR"
    And the JSON response field "laborCost" equals "30"
    And the response body contains "Oelfilter"
    And the response body contains "HF-204"
    And the vehicle "bike" has 1 maintenance log

  Scenario: A log without any amount has no total cost
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      {
        "performedAt": "2026-04-01",
        "mileageAtPerformed": 8700,
        "materials": [ { "name": "Kettenspray", "quantity": 1, "unit": "PIECE" } ]
      }
      """
    Then the response status code is 201
    And the JSON response field "totalCost" equals ""

  Scenario: Updating a log replaces its materials
    Given a maintenance log "service" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "materials": [ { "name": "Alter Filter", "quantity": 1, "unit": "PIECE", "price": 5 } ] }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "materials": [ { "name": "Neuer Filter", "quantity": 1, "unit": "PIECE", "price": 6 } ] }
      """
    Then the response status code is 200
    And the JSON response field "totalCost" equals "6"
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}"
    Then the response body contains "Neuer Filter"
    And the response body does not contain "Alter Filter"

  Scenario Outline: An invalid material saves nothing
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "newTasks": [ { "name": "Spiegel ersetzt" } ], <fields> }
      """
    Then the response status code is 400
    And the vehicle "bike" has 1 maintenance task
    And the vehicle "bike" has 0 maintenance logs

    Examples:
      | fields                                                                                  |
      | "materials": [ { "name": "Filter", "quantity": 1, "unit": "PIECE", "taskId": 999999 } ] |
      | "materials": [ { "name": "Filter", "quantity": 1, "unit": "PIECE", "price": 12.505 } ]  |
      | "materials": [ { "name": "Filter", "quantity": 1.2345, "unit": "LITER" } ]              |
      | "materials": [ { "name": "   ", "quantity": 1, "unit": "PIECE" } ]                      |
      | "laborCost": 10.001                                                                     |
      | "laborCost": -1                                                                         |

  Scenario: A material cannot reference a task that is not performed by the log
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "materials": [ { "name": "Filter", "quantity": 1, "unit": "PIECE", "taskId": {oilChange} } ] }
      """
    Then the response status code is 400

  Scenario: More than 50 materials are rejected
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "materials": [
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" },
        { "name": "Teil", "quantity": 1, "unit": "PIECE" }
      ] }
      """
    Then the response status code is 400

  Scenario: Delete a maintenance log with materials
    Given a maintenance log "withParts" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "materials": [ { "name": "Filter", "quantity": 1, "unit": "PIECE", "price": 5 } ] }
      """
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{withParts}"
    Then the response status code is 204

  Scenario: Changing the currency affects only new logs
    Given a maintenance log "old" exists for vehicle "bike" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "laborCost": 10 }
      """
    When a PATCH request is sent to "/api/v1/auth/me" with body:
      """
      { "currency": "CHF" }
      """
    Then the response status code is 200
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-04-02", "mileageAtPerformed": 8750, "laborCost": 20 }
      """
    Then the response status code is 201
    And the JSON response field "currency" equals "CHF"
    When a GET request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{old}"
    Then the JSON response field "currency" equals "EUR"
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{old}" with body:
      """
      { "performedAt": "2026-04-01", "mileageAtPerformed": 8700, "laborCost": 15 }
      """
    Then the response status code is 200
    And the JSON response field "currency" equals "EUR"
    And the JSON response field "totalCost" equals "15"

  Scenario: Reject creating a maintenance log without a date
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "mileageAtPerformed": 8200 }
      """
    Then the response status code is 400
    And the vehicle "bike" has 0 maintenance logs

  Scenario: Update a maintenance log that does not exist
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/999999" with body:
      """
      { "performedAt": "2026-01-02", "mileageAtPerformed": 8150 }
      """
    Then the response status code is 404

  Scenario: Changing the performed tasks of a log moves the status
    Given a maintenance task "chain" exists for vehicle "bike" with body:
      """
      { "name": "Lube chain", "intervalKm": 5000 }
      """
    And a maintenance log "service" exists for vehicle "bike" with body:
      """
      { "performedAt": "{today}", "mileageAtPerformed": 8000, "performedTaskIds": [{oilChange}] }
      """
    And the vehicle "bike" has the maintenance tasks:
      | name       | status  |
      | Oil change | OK      |
      | Lube chain | OVERDUE |
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}" with body:
      """
      { "performedAt": "{today}", "mileageAtPerformed": 8000, "performedTaskIds": [{chain}] }
      """
    Then the response status code is 200
    And the JSON response array field "performedTaskIds" contains "{chain}"
    And the response body does not contain "[{oilChange}]"
    And the vehicle "bike" has the maintenance tasks:
      | name       | status  |
      | Oil change | OVERDUE |
      | Lube chain | OK      |

  Scenario: Deleting the only log of a task makes it due again
    Given a maintenance log "service" exists for vehicle "bike" with body:
      """
      { "performedAt": "{today}", "mileageAtPerformed": 8000, "performedTaskIds": [{oilChange}] }
      """
    And the vehicle "bike" has the maintenance tasks:
      | name       | status | lastServiceMileage |
      | Oil change | OK     | 8000               |
    When a DELETE request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{service}"
    Then the response status code is 204
    And the vehicle "bike" has the maintenance tasks:
      | name       | status  | lastServiceMileage |
      | Oil change | OVERDUE |                    |

  Scenario: Resending an entry with the same client entry id creates no duplicate
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000a001", "performedAt": "2026-01-15", "mileageAtPerformed": 8200, "performedTaskIds": [{oilChange}] }
      """
    Then the response status code is 201
    And the JSON response field "clientEntryId" equals "5b2c3f8e-1d4a-4c1e-9f00-00000000a001"
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000a001", "performedAt": "2026-01-16", "mileageAtPerformed": 9999, "notes": "changed" }
      """
    Then the response status code is 200
    And the JSON response field "mileageAtPerformed" equals "8200"
    And the vehicle "bike" has 1 maintenance log

  Scenario: Entries without client entry id are created every time
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 8200 }
      """
    Then the response status code is 201
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "performedAt": "2026-01-15", "mileageAtPerformed": 8200 }
      """
    Then the response status code is 201
    And the vehicle "bike" has 2 maintenance logs

  Scenario: The same client entry id on another vehicle is a separate entry
    Given a vehicle "car" exists with body:
      """
      { "name": "Car", "type": "CAR", "modelYear": 2020, "firstRegistrationDate": "2020-01-01", "currentMileage": 30000 }
      """
    When a POST request is sent to "/api/v1/vehicles/{bike}/maintenance-logs" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000a002", "performedAt": "2026-01-15", "mileageAtPerformed": 8200 }
      """
    Then the response status code is 201
    When a POST request is sent to "/api/v1/vehicles/{car}/maintenance-logs" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000a002", "performedAt": "2026-01-15", "mileageAtPerformed": 30100 }
      """
    Then the response status code is 201
    And the vehicle "car" has 1 maintenance log

  Scenario: Updating a log keeps its client entry id
    Given a maintenance log "entry" exists for vehicle "bike" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000a003", "performedAt": "2026-01-15", "mileageAtPerformed": 8200 }
      """
    When a PUT request is sent to "/api/v1/vehicles/{bike}/maintenance-logs/{entry}" with body:
      """
      { "clientEntryId": "5b2c3f8e-1d4a-4c1e-9f00-00000000ffff", "performedAt": "2026-01-15", "mileageAtPerformed": 8300 }
      """
    Then the response status code is 200
    And the JSON response field "clientEntryId" equals "5b2c3f8e-1d4a-4c1e-9f00-00000000a003"

