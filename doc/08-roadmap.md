# 08 Roadmap

## 1. Build order

The first milestone is a thin, complete slice with Porelo as the pilot: one journey on the command line, a
review in IntelliJ, and a narrated video of both (10). More surfaces follow once the foundation has proved itself.

| # | Step | Result |
|---|---|---|
| 1 | Module contract, checkpoint format, runner, and `provewalk check`, `run`, and `resume` | A journey with sample modules stops and resumes |
| 2 | CLI surface, environment description, preflight check, and cleanup | Pilot journey P1 runs on one real machine |
| 3 | IntelliJ surface | Pilot journey P2 runs; IDE plugins can be tested |
| 4 | Recording, pointer, bubbles, and AI narration | A narrated video of both pilot journeys |
| 5 | Reports, failure classes, notifications, and scheduled runs | Both pilot journeys run every night |
| 6 | SSH and web surface | Journeys can use several machines and a browser |
| 7 | Desktop control interface, first for Flutter | Desktop apps can be tested |
| 8 | Snapshots at branch points, pairwise variants, and weekly runs | Broad coverage at a reasonable cost |
| 9 | API and MCP surfaces, plugin documentation, and example project | Other projects can adopt Provewalk on their own |

Timeline events are part of the core from step 1, so step 4 does not require changes to existing modules.

Steps 6 and 7 are independent and can be swapped. The first version is ready to share when two
different products use the same core without changing it.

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
6. **Name:** Are GitHub repositories and trademark registers free of conflicts with "Provewalk"?
