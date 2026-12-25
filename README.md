# Provewalk

[![Java Maven Build](https://github.com/fuinorg/provewalk/actions/workflows/maven.yml/badge.svg)](https://github.com/fuinorg/provewalk/actions/workflows/maven.yml)
[![LGPLv3 License](https://img.shields.io/badge/license-LGPLv3-blue.svg)](LICENSE)

> **Walk it once. Prove it every night.**

**Provewalk turns a real user journey, written in plain sentences, into both an automated end-to-end test and a narrated
video tutorial.**

What makes it special is the combination:

- 🧭 **One journey across all surfaces.** Go from the terminal to the IDE and on to the browser in the same journey
  ([what works today](#why-use-it)).
- 🎬 **Test and video from one source.** The journey that proves your product also explains it. When the product changes,
  record it again.
- ⏯️ **Continue where it stopped.** Provewalk saves its progress after every step. When something fails, fix the cause
  and go on from there, instead of starting a long journey over.

**Status:** early development. The `provewalk` command validates, runs, and resumes journeys on one machine through the
`cli`, `ide` and `desktop` surfaces, writes checkpoints and timelines, and removes what a run created. `provewalk present` plays a
journey for a viewer by typing its commands into the terminal, and `provewalk render` turns a [recording](video/README.md)
of it into a narrated video. Resuming a journey in the IDE has only been tested with a stand-in for the IDE so far. The
[documents](doc/README.md) describe the target. [Chapter 07](doc/07-architecture.md) states which building blocks have
been tried in prototypes.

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

## Why use it?

You still write the code that knows your product: how to do something, and how to see that it worked. Provewalk does
the rest:

- **Use your product like a person.** Provewalk works through the same surfaces as your users
  (✅ available, 🚧 work in progress):
  - ✅ **Terminal**, including commands that ask questions or fill the whole screen
  - ✅ **IntelliJ-based IDEs**
  - 🚧 **Desktop** apps on Linux, first those built with Flutter ([first version](surface-desktop/README.md))
  - 🚧 **Web** pages in a browser
  - 🚧 **API** calls over HTTP or RPC
  - 🚧 **MCP** tools
- **Check the real result.** Every step must say what has to be true afterward, and this is checked independently of the
  surface that acted. "No error" is not enough.
- **Clean up.** Your steps report what they create, and one command removes it with the code you provide.
- **Reuse steps.** Write a step once and use it in many journeys.

**It pays off** for long journeys through a terminal and an IDE, above all if you also want videos.

**Use something else** for short tests (JUnit is enough) and for pure web applications (Playwright fits better, since
Provewalk has no web surface yet).

## More

- [Getting started](doc/getting-started.md): test your own software and make a narrated video of it, step by step
- [Example](example/README.md): a small, complete project to copy
- [Documents](doc/README.md): how it works in detail, with a [glossary](doc/10-glossary.md)
- [Building](doc/11-building.md): how to build Provewalk itself, and which libraries a project needs

## License

[GNU Lesser General Public License, version 3](LICENSE)
