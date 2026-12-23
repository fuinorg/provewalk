# 10 Pilot: Porelo

Porelo is the first project to use Provewalk. It runs AI agents in containers and holds back what they produce: an
agent's push waits at a **gate** on the machine until a person approves it.

The pilot follows someone who is new to Porelo. They have an existing Java project built with Maven, start an agent in
it from the command line, and then review the new code in IntelliJ. The finished pilot proves this workflow with
automated tests and explains it in a narrated video.

| Journey | Surface | What it shows |
|---|---|---|
| **P1** First task in an existing Maven repository | `cli` | An agent changes Java code, and the change waits for a decision |
| **P2** Review the new code in IntelliJ | `cli`, then `ide` | A person reads and approves exactly that change in the IDE |

P1 ends where P2 needs to begin: with Java code waiting at the gate. P2 reuses every module of P1.

**The pilot has five stages. Each one produces a usable result:**

| Stage | Adds | Result |
|---|---|---|
| **1** Command line | Core, `cli` surface, readers | P1 runs as an automated test |
| **2** IntelliJ | `ide` surface | P2 runs as an automated test |
| **3** Recording | Presentation run, visible terminal, screen recording, timeline | A plain video of the complete workflow |
| **4** Pointer and bubbles | Overlays, zoom, chapters | A video that can be followed without sound |
| **5** Narration | Explanations, AI voice, subtitles | The finished explanatory video |

## 1. Scope

- One Linux machine with the role `workstation`, used by one test account
- A small existing Maven repository with a commit history, cloned from a local bare repository as its `origin`
- No Porelo project file. The repository goes into Porelo's built-in project `default`, which is `guarded`.
- A scripted agent instead of a real AI model, so runs are repeatable and cost nothing
- No code host, network account, or access token

Not included: several machines, pull requests, rejecting work, Maven builds inside the container, and the Porelo
desktop app.

## 2. The example repository

```text
greeting/
  pom.xml
  src/main/java/com/example/Greeting.java
  src/test/java/com/example/GreetingTest.java
```

The agent's task is to greet a person by name. Its prepared change modifies `Greeting.java` and `GreetingTest.java`.
The change is small enough to understand at a glance, but it is real Java code with a meaningful diff. The repository
and the change are kept as test data in `porelo-journeys`, where a regular Maven build proves that both versions
compile and pass their tests.

## 3. Journey P1: First task in an existing Maven repository

```gherkin
Feature: First task in an existing Maven repository

  Scenario: An agent changes Java code and the change waits for review
    Given the environment is ready
    And the existing Maven repository "greeting"
    When the person starts task "work" in "greeting" on cli
    And the agent of "work" delivers the change "greet-by-name"
    Then the change of "work" waits at the gate
```

| Module | Entry | Action | Outcome |
|---|---|---|---|
| **Environment is ready** | Machine reachable | Restore and run the preflight check | All checks pass |
| **Existing repository** | Directory does not exist | Create the `origin` and clone it | Checkout is clean and matches `origin` (lasting) |
| **Start task** | Clean checkout, no task with this name | Run `porelo task start` in the checkout | Task is running in project `default` (transient); the repository is listed there (lasting) |
| **Agent delivers a change** | Task is running | Apply the prepared change in the container, commit, and push | The push succeeds and creates one new commit at the gate (transient) |
| **Change waits at the gate** (wait) | The agent has pushed | None | The waiting commit contains exactly the two Java files; the checkout and `origin` are unchanged |

The last check is the point of the journey: **the new code exists, but it has not touched the person's repository.**

**What the person types:**

```sh
cd ~/greeting
porelo task start work
```

**What the test adds:**

```sh
porelo task start work --agent stub --detach --clearance deny
```

The additional options select the test agent, return without opening a session, and block unexpected connections
without asking.

**The scripted agent:** Porelo's stub agent keeps the task running. Its built-in push writes only a timestamp file, so
the module plays the agent's part itself: it runs `git apply`, `git commit`, and `git push` in the container as the
user `agent`. The container, the gate, and the push are real; only the thinking is replaced.

**Results saved in the checkpoint:** checkout, `origin`, task, initial commit, waiting commit.

## 4. Journey P2: Review the new code in IntelliJ

```gherkin
Feature: Review the agent's Java code in IntelliJ

  Scenario: The person approves the change in the IDE
    Given the environment is ready
    And the existing Maven repository "greeting"
    And the person starts task "work" in "greeting" on cli
    And the agent of "work" delivers the change "greet-by-name"
    And the change of "work" waits at the gate
    When the person opens "greeting" on ide
    And the person opens the review of "work" on ide
    And the person approves "work" on ide
    Then the change of "work" is on its own branch in "greeting"
```

| Module | Entry | Action | Outcome |
|---|---|---|---|
| **Open project** | Checkout exists | Start IntelliJ with the plugin and open the checkout | The project is open and the IDE is ready (transient) |
| **Open review** | The commit waits at the gate | Show the waiting pushes and click the push | The review lists the same changed files as Git (display) |
| **Approve** | The review is open at the waiting commit | Click *Approve*, keep the suggested branch, confirm | The push no longer waits at the gate (lasting) |
| **Change is in the checkout** (wait) | The push was approved | None | Branch `porelo/work` in the checkout points to exactly the reviewed commit; `main`, the working copy, and `origin` are unchanged (lasting) |

**IDE controls:** The Porelo plugin already gives its controls fixed component names for end-to-end tests.

| Step | Control |
|---|---|
| Show the waiting pushes | Action `Porelo.ShowWaiting` |
| Find and click the push | `porelo.waiting.tree`, row containing the push name |
| Read the changed files | `porelo.review.files` |
| See the Java diff | `porelo.review.diff` |
| Approve | `porelo.review.approve` |
| Check the branch and confirm | `porelo.approve.branch`, `porelo.approve.ok` |

The report includes a screenshot of the open Java diff. If the plugin asks an unexpected question, the module fails
instead of confirming it.

## 5. The video

The video tells one continuous story of about three to four minutes. It is generated from P2, because P2 contains all
steps of P1.

| Scene | On screen | Bubble | Spoken explanation |
|---|---|---|---|
| **1** Starting point | Terminal in `greeting`, project files | An ordinary Maven project | This is a small Java project. We would like an AI agent to improve it, but we want to stay in control. |
| **2** Start the agent | The command is typed; Porelo reports the task | One command starts the agent | One command is enough. The agent works in its own container and gets a copy of our code. |
| **3** The agent works | The prepared change is committed and pushed | The agent delivers its change | The agent changes a class and its test, and then hands in its work. |
| **4** Nothing has changed yet | `porelo gate pending`, then `git status` | The change waits at the gate | The new code is waiting at the gate. Our own project is still untouched. |
| **5** Open the review | IntelliJ, list of waiting pushes | Open the waiting change | We switch to IntelliJ. The Porelo plugin shows what is waiting for us. |
| **6** Read the code | Java diff, enlarged | Read exactly what was written | Here we see every line the agent changed, just like in a normal code review. |
| **7** Approve | *Approve* and the branch name | Approve what you have read | We approve the change. Only the commit we have just read is passed on. |
| **8** Result | Terminal with the new branch | On its own branch | The work is now in our project, on its own branch. We decide when to merge it. |

**Details:**

- The terminal and IntelliJ are shown on the same virtual display, so the video has no break between them.
- The commands in scenes 4 and 8 are for the viewer. The outcomes are still verified by the readers.
- Scene 2 shows the actual command, including the test agent. A visible note says: *Scripted agent for demonstration*.
- Building the environment and starting the IDE are hidden or shortened.
- The first version is in English. A German version needs only a second explanation file and a second presentation run.

## 6. Readers

| Question | Source |
|---|---|
| Is the repository in `default`? | `porelo project default list --json` |
| Is the task running? | `porelo task list --json` |
| Which commit waits at the gate? | Git: `refs/porelo/incoming/<task>` in the repository's gate mirror |
| What does the commit change? | Git: comparison with the initial commit |
| What has reached the checkout? | Git: branches of the checkout |
| Is `origin` unchanged? | Git: branches of the bare repository |
| Is the checkout unchanged? | `git status` and the current commit |

The gate mirror is an internal detail of Porelo, although its own acceptance tests read it the same way. `porelo gate
pending` has no JSON output today. A `--json` option would be a better long-term contract.

## 7. Environment

| Needed | Purpose |
|---|---|
| Porelo and its daemon | Product under test |
| Package `porelo-agent-stub` from the same Porelo build | Test agent; not intended for regular use |
| The stub's test provider and a fake credential in a vault | The task needs a credential to start |
| Porelo plugin as a ZIP file | Installed in the test IDE by P2 |
| IntelliJ IDEA 2026.1 or newer, a JDK, and Xvfb | IDE surface for P2 |
| Terminal emulator, `ffmpeg`, and a fixed font | Recording and rendering (stages 3 to 5) |
| Access to a text-to-speech provider | Narration (stage 5) |
| Maven dependencies of the example in the local repository | The IDE can open the project without a network connection |

**Rules:**

- The account is used only for tests and holds no real credentials. The IDE's remote connection has no authentication,
  so no other people use the machine.
- The vault is unlocked without a time limit. A time limit can expire when a snapshot is restored.
- The task image is built while the environment is prepared, so its build time is not part of the journey.
- Porelo and plugin come from builds that work together. Their commits appear in the report.
- Each IDE run starts with fresh configuration, system, and plugin directories.

**Preflight check:** the daemon responds, the vault is unlocked, the stub agent is installed, and nothing is left over
from earlier runs. For P2, also: the plugin ZIP exists, Xvfb is installed, and the IDE's remote port is free.

**Cleanup:** the task, the entry in `default`, the gate mirror, the checkout, and `origin`; for P2, also the IDE process
and its directories.

## 8. Build order

| Stage | Step | Done when |
|---|---|---|
| 1 | Minimal core: contract, runner, checkpoint, timeline events, `check`, `run` | A journey with sample modules passes and stops correctly |
| 1 | Example repository, CLI surface, readers, and the modules of P1 | **P1 passes in a clean run** |
| 1 | `resume` and `clean` | P1 resumes after a forced stop without starting a second task; cleanup leaves nothing behind |
| 2 | IntelliJ surface: start the IDE, install the plugin, find controls | A test opens the project and the list of waiting pushes |
| 2 | The modules of P2 | **P2 passes in a clean run** |
| 3 | `present`: visible terminal, shared display, recording | **A plain video shows the complete workflow** |
| 4 | `render`: pointer, click marks, bubbles, zoom, chapters | **The video is understandable without sound** |
| 5 | Explanations, speech, pauses, subtitles | **The narrated video is finished** |

An HTML report and the nightly schedule follow after the pilot. They can also be built in parallel from stage 2 on.

The generic parts are created in the Provewalk repository. Porelo's modules, readers, journeys, explanations, and test data
live in `porelo-journeys`.

## 9. Acceptance criteria

1. P1 and P2 each pass ten clean runs in a row.
2. P2 uses the modules of P1 without changing them.
3. If the agent does not push, P1 stops and says that no change is waiting.
4. If P2 stops before the approval, it resumes there without starting a new task.
5. If P2 stops after the approval was sent, it resumes without approving again.
6. The Provewalk core contains no reference to Porelo.
7. After cleanup, no task, repository entry, or test repository remains.
8. One command records the workflow, and one command renders the video. No manual editing is needed.
9. The pointer reaches each control before the click, and no bubble covers the control it explains.
10. Speech, bubble, and action belong together at every step; no explanation is cut off.
11. A changed button position in the product needs only a new run, not a change to the video definition.
12. A person who does not know Porelo can describe the workflow correctly after watching the video.

## 10. To be verified

- **Where an approval in the IDE sends the work.** For a task started in a checkout, Porelo states that approved work goes
  back to that checkout as `porelo/<task>` and that it never reaches `origin`. One manual run through the plugin confirms
  this before P2 is built.
- **Opening and approving a review through IDE Starter.** So far, the IDE has been driven only with an empty list of
  pushes.
- **Opening the Maven project in a fresh IDE**, including the trust question and the Maven import.
- **The first start in a Maven repository.** At a terminal, Porelo offers settings for Maven. The test runs without a
  terminal and expects no question.
- **Terminal and IDE on one display.** IDE Starter normally starts its own virtual display. If it cannot use a shared
  one, both are recorded separately and joined in the rendering.
- **Element positions from the IDE.** Pointer and zoom need the screen position of a component, including a row in a
  tree.
- **Voice quality**, especially the pronunciation of terms such as Porelo, Maven, and IntelliJ.
- **Duration.** Time limits are set after the first measured runs.

## 11. Next journeys

Once P1 and P2 are stable, these steps add the most with the least effort:

1. **Accept Porelo's Maven settings** at the first start and run `mvn test` in the container.
2. **Approve on `cli`** with `porelo approve`, which brings the change into the checkout.
3. **Reject in IntelliJ**, with the reason reaching the agent.
4. **A push that moves during the review**, which must not be approved unseen.
5. **A real AI agent** in a weekly run, with checks on the workflow rather than on the exact code.
