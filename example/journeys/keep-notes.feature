Feature: Keep notes

  Scenario: An older note survives a newer one
    Given there are no notes yet
    When the person writes the note "Buy milk" on cli
    And the person writes the note "Call Anna" on cli
    And the person lists the notes on cli
    Then the note "Buy milk" is still there
