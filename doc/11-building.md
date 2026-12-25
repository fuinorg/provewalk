# 11 Building

Requires JDK 25. The libraries run on Java 21 or later.

```sh
./mvnw clean verify
```

| Module | Artifact | Content |
|---|---|---|
| [core](../core) | `org.fuin.provewalk:provewalk-core` | Module contract, runner, checkpoint, timeline, report, cleanup |
| [surface-cli](../surface-cli) | `org.fuin.provewalk:provewalk-surface-cli` | Runs commands and records them in the timeline |
| [display](../display) | `org.fuin.provewalk:provewalk-display` | A virtual screen for programs with windows, and its recording |
| [surface-intellij](../surface-intellij) | `org.fuin.provewalk:provewalk-surface-intellij` | Works with an IntelliJ-based IDE and records it in the timeline |
| [surface-desktop](../surface-desktop) | `org.fuin.provewalk:provewalk-surface-desktop` | Works with a desktop app, first those built with Flutter, and records it in the timeline |
| [video](../video) | `org.fuin.provewalk:provewalk-video` | Makes narrated videos from recorded runs |
| [cli](../cli) | `org.fuin.provewalk:provewalk-cli` | The `provewalk` command |

## Using it in a project

[Getting started](getting-started.md) leads through this with an [example](../example/README.md) to copy. This section holds what
your build needs.

Until the first release there are only snapshots. Every push to `main` publishes one to the
[snapshot repository of Maven Central](https://central.sonatype.com/repository/maven-snapshots/org/fuin/provewalk/),
which has to be added to the project's `pom.xml` or to the `settings.xml`:

```xml
<repository>
    <id>central-portal-snapshots</id>
    <url>https://central.sonatype.com/repository/maven-snapshots/</url>
    <releases>
        <enabled>false</enabled>
    </releases>
    <snapshots>
        <enabled>true</enabled>
    </snapshots>
</repository>
```

A project needs the command, and the surfaces its journeys use:

```xml
<dependency>
    <groupId>org.fuin.provewalk</groupId>
    <artifactId>provewalk-cli</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
<dependency>
    <groupId>org.fuin.provewalk</groupId>
    <artifactId>provewalk-surface-cli</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

For `provewalk render`, it also needs [`provewalk-video`](../video/README.md).

A project contributes its modules, readers, and surfaces through an implementation of `org.fuin.provewalk.core.Project`
that is registered as a `ServiceLoader` service.

For AI agents that work in such a project, copy the skills
[provewalk-journeys](../.agents/skills/provewalk-journeys/SKILL.md) and
[provewalk-runs](../.agents/skills/provewalk-runs/SKILL.md) into its folder for skills.

## Publishing

The build on GitHub signs and deploys every push to `main` with the profile `central-sonatype-release` of the parent POM.

- **A version that ends with `-SNAPSHOT`** is available at once.
- **A release** is a push with a version without `-SNAPSHOT`. It waits in the
  [portal of Sonatype](https://central.sonatype.com/publishing/deployments) until it is published there by hand. The build
  refuses a release that still depends on a snapshot.
