# 04 Journeys and Variants

## 1. Writing a journey

A journey is a Gherkin feature file. It contains one scenario, or one scenario outline whose examples are the
variants. Each sentence maps to exactly one module. A parameter value is a single word or is written in double quotes.
Provewalk uses Gherkin as a notation only: its own runner controls execution, because resuming, rewinding, and sharing
steps between variants are not possible with Cucumber's runner.

The runner checks the whole file before it starts. An unknown sentence, an unsupported surface, or an unbound role
stops the run before any module acts.

## 2. Example: approving a document

The example product has a CLI, a desktop app, and a web app. An author submits a document, and an approver decides.

```gherkin
Feature: Approve a document

  Scenario Outline: A submitted document is approved and archived
    Given the environment is ready
    And author creates document "report" on cli
    When author submits "report" on cli
    And approver approves "report" on <surface>
    Then the archive job finishes for "report"
    And author sees "report" as approved on desktop

    Examples:
      | surface |
      | web     |
      | desktop |
```

| Module | Kind | Main outcome | Verified through |
|---|---|---|---|
| Environment is ready | Environment | Preflight check passes | Environment readers |
| Create document | Action | Document exists (lasting) | API |
| Submit document | Action | Document waits for approval (transient) | API |
| Approve document | Action | Document is approved (lasting) | API |
| Archive job finishes | Wait | Archive contains the document (lasting) | Archive storage |
| Author sees the status | Action | Displayed status is correct (display) | Desktop app compared with API |

The first three modules are identical in both variants. The runner can play them once and branch before the approval
(section 4).

## 3. Variants

Typical variant dimensions:

| Dimension | Examples |
|---|---|
| Surface | CLI, web, desktop |
| Machine | Workstation, server |
| Service | Real, stub |
| Identity | Author, approver, administrator |
| Decision | Approve, reject |
| Disruption | None, server restart, lost connection |
| Operating system | Ubuntu, Fedora |

Running every combination is rarely practical. Provewalk uses:

- **a fixed set** of main variants every night, so results are comparable from one night to the next;
- **pairwise coverage** in a longer weekly run, so each pair of compatible values occurs together at least once.

Invalid combinations are declared as constraints and never generated.

## 4. Sharing the beginning of variants

Variants with the same beginning can share it if the environment supports snapshots:

1. The runner plays the shared modules once.
2. It takes a snapshot of all machines at the branch point.
3. It restores that snapshot before each additional variant.

State outside the machines, such as data in an external service, is not covered by a snapshot. Sharing is therefore
allowed only if that state can be restored too or later modules do not change it. Otherwise, each variant runs from
the beginning. A run with shared beginnings does not count as a clean run for each variant.

## 5. Choosing journeys

Good candidates are:

- a new user's first steps;
- the product's most important workflow from start to finish;
- a workflow that involves two people;
- an update from the latest release with existing data and work in progress;
- recovery after a restart in the middle of a workflow.

Long journeys can have a prepared entry point in the middle. Later modules are then tested even when an early module
fails.
