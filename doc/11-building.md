# 11 Building

Requires JDK 25. The libraries run on Java 21 or later.

```sh
./mvnw clean verify
```

| Module | Artifact | Content |
|---|---|---|
| [core](../core) | `org.fuin.provewalk:provewalk-core` | Module contract, runner, checkpoint, timeline, report, cleanup |
| [surface-cli](../surface-cli) | `org.fuin.provewalk:provewalk-surface-cli` | Runs commands and records them in the timeline |
| [surface-intellij](../surface-intellij) | `org.fuin.provewalk:provewalk-surface-intellij` | Works with an IntelliJ-based IDE and records it in the timeline |
| [cli](../cli) | `org.fuin.provewalk:provewalk-cli` | The `provewalk` command |

A project contributes its modules, readers, and surfaces through an implementation of `org.fuin.provewalk.core.Project`
that is registered as a `ServiceLoader` service.
