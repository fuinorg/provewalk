# 08 Roadmap

## 1. Plan

What is planned, in progress, and done is tracked on GitHub:

- [Milestones](https://github.com/fuinorg/provewalk/milestones): the steps, in the order in which they are built
- [Roadmap](https://github.com/orgs/fuinorg/projects/1): all issues in one view
- [Issues](https://github.com/fuinorg/provewalk/issues): the single pieces of work, also for ideas and bugs

What is already finished is listed in the [change log](../CHANGELOG.md).

The first version is ready to share when two different products use the same core without changing it.

## 2. Success metrics

| Metric | Goal |
|---|---|
| Time from a fix to the next result | Close to the duration of the stopped module, not the whole journey |
| Idle time while a run is on hold | As low as possible |
| Failures caused by the environment | A falling share |
| Time from failure to known cause | Falling |
| Journeys still checked by hand | Falling |
| Modules used by more than one journey | A rising share |

Baseline values are measured in the pilot project.

## 3. Risks

| Risk | Response |
|---|---|
| Too many journeys, too slow | Clear scope (01), fixed nightly set, time budget per tier |
| Repairs hide product defects | Strict mode for clean runs; every repair is reported |
| The core becomes too specific to one product | A second, different pilot before the first stable release |
| Plugins multiply the maintenance effort | Few official plugins and a stable plugin interface |
| The test build differs from the shipped package | Same sources, release mode, and a smoke test of the shipped package |

## 4. Open questions

1. **Second project:** Which product is different enough from Porelo to prove that the core is general?
2. **First environment provider:** Virtual machines with snapshots, or containers for an easier start?
3. **Other languages:** Is Java enough for module authors, or is a protocol for modules in other languages needed later?
4. **Distribution:** A Java library only, or also a standalone executable?
5. **Voice:** Which text-to-speech provider and voice fit best, and does the provider supply word timestamps?
