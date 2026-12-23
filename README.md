# Provewalk

> **Walk it once. Prove it every night.**

Provewalk turns real user journeys into automated end-to-end tests that span CLIs, desktop apps, IDEs, and the web,
even across multiple machines. You build journeys from reusable modules, and each module's outcome is verified
independently of the interface that performed the action. When something fails, fix it and resume where it stopped
instead of starting over. The same journeys can be turned into narrated videos that explain the product.

[![Java Maven Build](https://github.com/fuinorg/provewalk/actions/workflows/maven.yml/badge.svg)](https://github.com/fuinorg/provewalk/actions/workflows/maven.yml)
[![LGPLv3 License](https://img.shields.io/badge/license-LGPLv3-blue.svg)](LICENSE)

**Status:** early development. The `provewalk` command validates, runs, and resumes journeys on one machine through the
`cli` and `ide` surfaces, writes checkpoints and timelines, and removes what a run created. `provewalk present` plays a
journey for a viewer by typing its commands into the terminal. Nothing is recorded yet. The documents below describe
the target. [Chapter 07](doc/07-architecture.md) states which building blocks have been tried in prototypes.

## The idea in brief

- A **journey** is something a person really does with a product, written as readable Gherkin sentences.
- Each sentence calls a **module**: a small building block with a fixed contract of **entry** (the state it needs),
  **action** (what the person does), and **outcome** (what must be true afterward).
- A module can act through different **surfaces**, such as a CLI, a desktop app, an IDE, or a web page. The surface is
  a parameter, so one journey covers many **variants**.
- **Readers** verify outcomes independently of the surface that acted.
- Journeys name **roles**, not machines. An environment description binds roles to real machines.
- The **runner** plays a journey, records a **checkpoint** after every passing module, and resumes at the module that
  stopped.

## Documents

| File | Content |
|---|---|
| [01-purpose-and-scope.md](doc/01-purpose-and-scope.md) | The problem, what Provewalk proves, and what it leaves to other tests |
| [02-surfaces-and-environment.md](doc/02-surfaces-and-environment.md) | Surfaces, readers, roles, identities, services, environment |
| [03-modules.md](doc/03-modules.md) | The module contract, module kinds, outcomes |
| [04-journeys-and-variants.md](doc/04-journeys-and-variants.md) | How journeys are written, a complete example, variants |
| [05-runner-and-resume.md](doc/05-runner-and-resume.md) | Execution, stopping, checkpoints, resuming after a fix |
| [06-operation.md](doc/06-operation.md) | Test tiers, reports, handling failures, cleanup, security |
| [07-architecture.md](doc/07-architecture.md) | Core, plugins, technology, feasibility |
| [08-roadmap.md](doc/08-roadmap.md) | Build order, success metrics, open questions |
| [09-walkthrough-videos.md](doc/09-walkthrough-videos.md) | Narrated videos generated from journeys: recording, pointer, bubbles, AI voice |

## Glossary

| Term | Meaning |
|---|---|
| Journey | An ordered list of modules with parameters |
| Variant | The same journey with different parameter values |
| Module | A reusable building block with entry, action, and outcome |
| Surface | The interface through which an action is performed |
| Reader | An independent, read-only source for verifying state |
| Role | A named machine position in a journey, such as `workstation` or `server` |
| Checkpoint | The saved progress and results of a run |
| Timeline | The record of what happened when and where on the screen |
| Presentation run | A slower run that is recorded for a video |
| Clean run | A run from a fresh environment, start to finish, without a stop |

## Building

Requires JDK 25. The libraries run on Java 21 or later.

```sh
./mvnw clean verify
```

| Module | Artifact | Content |
|---|---|---|
| `core` | `org.fuin.provewalk:provewalk-core` | Module contract, runner, checkpoint, timeline, report, cleanup |
| `surface-cli` | `org.fuin.provewalk:provewalk-surface-cli` | Runs commands and records them in the timeline |
| `surface-intellij` | `org.fuin.provewalk:provewalk-surface-intellij` | Works with an IntelliJ-based IDE and records it in the timeline |
| `cli` | `org.fuin.provewalk:provewalk-cli` | The `provewalk` command |

A project contributes its modules, readers, and surfaces through an implementation of `org.fuin.provewalk.core.Project`
that is registered as a `ServiceLoader` service.

## License

[GNU Lesser General Public License, version 3](LICENSE)
