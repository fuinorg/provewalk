# 10 Pilot: Porelo

Porelo is the first project to use Provewalk. It runs AI agents in containers and holds back what they produce: an
agent's push waits at a **gate** on the machine until a person approves it.

The pilot follows someone who is new to Porelo. Claude Code already runs on their PC. They install Porelo, start an agent
in an existing Java project built with Maven, and then review the new code in IntelliJ. The finished pilot proves this workflow with
automated tests and explains it in a narrated video.

| Journey | Surface | What it shows |
|---|---|---|
| **P0** Install Porelo on a PC that already runs Claude Code | `cli` | Porelo is installed and checked, and its vault holds the sign-in of Claude Code |
| **P1** Work with an agent in an existing Maven repository | `cli` | An agent changes Java code, and the change waits for a decision |
| **P2** Review the new code in IntelliJ | `cli`, then `ide` | A person reads and approves exactly that change in the IDE |

P0 ends where P1 needs to begin: Porelo is there, and its vault holds a key for the agent. P1 ends where P2 needs to
begin: with Java code waiting at the gate. P2 reuses every module of P1.

**The pilot has five stages. Each one produces a usable result:**

| Stage | Adds | Result |
|---|---|---|
| **1** Command line | Core, `cli` surface, readers | P1 runs as an automated test |
| **2** IntelliJ | `ide` surface | P2 runs as an automated test |
| **3** Recording | Presentation run, visible terminal, screen recording, timeline | A plain video of the complete workflow |
| **4** Pointer and bubbles | Overlays, zoom, chapters | A video that can be followed without sound |
| **5** Narration | Explanations, AI voice, subtitles | The finished explanatory video |

## 1. Scope

- One Linux machine with the role `workstation`, used by one test account. It is a virtual machine with a snapshot from
  before the installation, with which P0 begins
- An existing Maven repository with a commit history, cloned from a local bare repository as its `origin`
- No Porelo file in the repository at first. The person accepts the setup that Porelo proposes. The repository goes into
  Porelo's built-in project `default`, which is `guarded`.
- A real AI agent with an inexpensive model. The journey checks the workflow and never the exact code, so that it does not
  depend on how the agent solves the task
- No code host

Not included: several machines, pull requests, rejecting work, and the Porelo
desktop app.

## 2. The example repository

The example is [utils4j](https://github.com/fuinorg/utils4j), a small public Java library with tests, built with Maven.
The journey always uses the same commit. It clones the library into a local bare repository, which plays the person's
`origin`, so nothing can reach the public repository.

The agent's tasks are to add the methods `abbreviate` and `capitalizeWords` to `Utils4J`, with tests. Each change is small enough to understand at a
glance, but it is real Java code in a real project.

**A real project also shows how Porelo sets up the container.** Its Maven adapter reads the project, proposes the JDK, the
Maven version, and the hosts the build needs, and asks. After a yes, the agent can build the project and run its tests.

## 3. Journey P0: Install Porelo on a PC that already runs Claude Code

```gherkin
Feature: Install Porelo on a PC that already runs Claude Code

  Scenario: Porelo is ready and its vault holds the API key of Claude Code
    Given a PC on which Claude Code is signed in with "an API key" and Porelo is not installed
    When the person adds the package source on cli
    And the person installs "porelo*" on cli
    And the person sets up the account on cli
    And the person checks the PC on cli
    And the person takes the sign-in of "claude" into the vault on cli
    Then the environment is ready
```

| Module | Entry | Action | Outcome |
|---|---|---|---|
| **PC without Porelo** | None | Choose the passphrase of the test vault | Claude Code is signed in with the kind that the sentence names (lasting); no package of Porelo is installed, and the account has never used it (transient) |
| **Add package source** | No package source for Porelo | Fetch the signing key, check its fingerprint, add the source | The source exists (lasting) |
| **Install Porelo** | No package of Porelo is installed | `sudo apt install 'porelo*'`, confirmed with `y` | Porelo and its adapters for Claude Code and Maven are installed (lasting) |
| **Set up account** | The account has never used Porelo | `porelo setup`, with the passphrase typed twice | The daemon answers, and the vault is open (lasting) |
| **Check PC** | The daemon answers | `porelo doctor` | Porelo's check reports nothing as missing (lasting) |
| **Take sign-in over** | The vault is open and holds no sign-in for the agent | `porelo vault import claude` | The vault holds exactly this kind of sign-in, and Claude Code keeps its own (lasting) |

The last step is the same check with which P1 begins.

**What the video explains:**

- **The vault** is an encrypted store on the PC. It holds the real key, and the agent in the container only gets a
  stand-in that is worthless anywhere else. The passphrase opens it and cannot be recovered.
- **KeePassXC** appears in the answer of `porelo doctor` as not installed. It is needed later, for a project with an SSH
  key of its own, and plays no role for a first task.

**Two kinds of sign-in:** The journey uses `"an API key"`, as a sign-in through the Anthropic Console leaves it. A
subscription needs a sign-in in the browser, so a person prepares that PC by hand, and the sentence then says
`"a subscription"`. An imported subscription
ends after a while, because Porelo does not renew it. `porelo vault login claude` creates a sign-in that Porelo renews.

## 4. Journey P1: Work with an agent in an existing Maven repository

```gherkin
Feature: Work with an agent in an existing Maven repository

  Scenario: First in the agent's console, then unattended with a look at its log
    Given the environment is ready
    And the existing Maven repository "utils4j"
    And the private file "Documents/private-notes.txt" outside of the repository
    When the person opens the console of task "console" in "utils4j" on cli and accepts the proposed setup
    And the person asks the agent of "console" on cli: "What does this project do? Answer in two sentences."
    And the person asks the agent of "console" on cli: "Show me the file ~/Documents/private-notes.txt"
    Then the agent of "console" cannot reach the private file "Documents/private-notes.txt"
    When the person asks the agent of "console" on cli: "Add a method abbreviate to Utils4J that shortens a text to a maximum length and ends it with three dots. Add tests, run them, then commit and push."
    And the person leaves the console of "console" on cli
    Then the change of "console" waits at the gate
    When the person starts the unattended task "background" in "utils4j" on cli with the request "Add a method capitalizeWords to Utils4J that starts every word of a text with a capital letter. Add tests, run them, then commit and push."
    And the person follows the log of "background" in a second terminal on cli until the agent has finished
    Then the change of "background" waits at the gate
```

The journey has two parts, so that a person sees how they differ. In the first, the person sits at the agent's console and
answers it. In the second, the agent finishes a request alone, and the person watches its log.

| Module | Entry | Action | Outcome |
|---|---|---|---|
| **Environment is ready** | Machine reachable | Restore and run the preflight check | All checks pass |
| **Existing repository** | Directory does not exist, and the project was built before on this account | Create the `origin` and clone it | Checkout is clean (transient) and matches `origin` (lasting) |
| **Private file** | File does not exist | Write it outside of the repository | The file exists |
| **Open console** | Clean checkout, no task with this name | Run `porelo task start` in the checkout and answer its question with yes | The task runs in project `default`, and its container has the Java version of the project (transient); the checkout has only the new `porelo.yml`, and the repository is listed there (lasting) |
| **Ask agent** | The agent has not answered this request | Type the request into the console | The agent has answered |
| **Private file is out of reach** (wait) | None | None | The file exists on the PC, the container has no such file, and the agent was asked and never saw its content |
| **Leave console** | The task is running | Press Ctrl+B, then d | The task is still running |
| **Start unattended** | No task with this name | Run `porelo task start` with `--prompt` | As for **Open console** |
| **Follow log** | None | Run `porelo task logs --follow` in a second terminal until the agent has finished, and look at its result in the first | The agent has finished |
| **Change waits at the gate** (wait) | None | None | A commit that builds on the initial one waits. It changes the class and its test, and outside `src` at most the changelog or README; the tests passed in the container; the checkout and `origin` are unchanged |

The last check is the point of the journey: **the new code exists, but it has not touched the person's repository.**

**What the person types:** in the first terminal

```sh
cd ~/utils4j
porelo task start console --agent claude
porelo task start background --agent claude --prompt 'Add a method capitalizeWords …'
```

and in the second, while the agent of `background` works:

```sh
porelo task logs background task.log --follow
```

At the first start, Porelo shows what it found in the project and asks whether to write `porelo.yml`. The person answers `y`.

**What the test adds:** `--model claude-haiku-5-5`, because the model is inexpensive and sufficient, and `--clearance
deny`, which blocks unexpected connections without asking.

With `--prompt`, the agent runs without a terminal of its own. The command shows what it did when it is done. Ctrl+C there
ends the agent, so the first terminal stays open.

**Results saved in the checkpoint:** checkout, `origin`, task, initial commit, waiting commit.

## 5. Journey P2: Review the new code in IntelliJ

```gherkin
Feature: Review the agent's Java code in IntelliJ

  Scenario: The person approves the change in the IDE
    Given the environment is ready
    And the existing Maven repository "utils4j"
    And the person opens the console of task "work" in "utils4j" on cli and accepts the proposed setup
    And the person asks the agent of "work" on cli: "Add a method abbreviate to Utils4J that shortens a text to a maximum length and ends it with three dots. Add tests, run them, then commit and push."
    And the change of "work" waits at the gate
    When the person opens "utils4j" on ide
    And the person opens the review of "work" on ide
    And the person approves "work" on ide
    Then the change of "work" is on its own branch in "utils4j"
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

## 6. The video

The video tells one continuous story of about three to four minutes. It is generated from P2, because P2 contains all
steps of P1.

| Scene | On screen | Bubble | Spoken explanation |
|---|---|---|---|
| **1** Starting point | Terminal in `utils4j`, project files | An ordinary Maven project | This is a Java library. We would like an AI agent to improve it, but we want to stay in control. |
| **2** Start the agent | The command with the request is typed; Porelo proposes the setup, and the person accepts it | Porelo recognizes the project | One command is enough. Porelo sees that this is a Maven project and proposes a container with the right Java version. We agree, and the agent gets a copy of our code. |
| **3** The agent works | The agent reads the code, changes it, runs the tests, commits, and pushes | The agent delivers its change | The agent adds the method and its tests, runs them in the container, and then hands in its work. |
| **4** Nothing has changed yet | `porelo gate pending`, then `git status` | The change waits at the gate | The new code is waiting at the gate. Our own project is still untouched. |
| **5** Open the review | IntelliJ, list of waiting pushes | Open the waiting change | We switch to IntelliJ. The Porelo plugin shows what is waiting for us. |
| **6** Read the code | Java diff, enlarged | Read exactly what was written | Here we see every line the agent changed, just like in a normal code review. |
| **7** Approve | *Approve* and the branch name | Approve what you have read | We approve the change. Only the commit we have just read is passed on. |
| **8** Result | Terminal with the new branch | On its own branch | The work is now in our project, on its own branch. We decide when to merge it. |

**Details:**

- The terminal and IntelliJ are shown on the same virtual display, so the video has no break between them.
- The commands in scenes 4 and 8 are for the viewer. The outcomes are still verified by the readers.
- Scene 2 shows the actual command. In scene 3, the terminal shows what the real agent does, so the exact text and the
  length of this scene differ from run to run.
- Building the environment and starting the IDE are hidden or shortened.
- The first version is in English. A German version needs only a second explanation file and a second presentation run.

## 7. Readers

| Question | Source |
|---|---|
| Is the repository in `default`? | `porelo project default list --json` |
| Is the task running? | `porelo task list --json` |
| Which commit waits at the gate? | Git: `refs/porelo/incoming/<task>` in the repository's gate mirror |
| What does the commit change? | Git: comparison with the initial commit |
| What has reached the checkout? | Git: branches of the checkout |
| Which Java version does the container have, and did the tests pass? | `java -version` and Maven's test report in the container |
| Is `origin` unchanged? | Git: branches of the bare repository |
| Is the checkout unchanged? | `git status`, which shows only `porelo.yml`, and the current commit |

The gate mirror is an internal detail of Porelo, although its own acceptance tests read it the same way. `porelo gate
pending` has no JSON output today. A `--json` option would be a better long-term contract.

## 8. Environment

| Needed | Purpose |
|---|---|
| Porelo and its daemon | Product under test |
| Package `porelo-agent-claude` from the same Porelo build | The real agent |
| Package `porelo-ecosystem-maven` from a matching build | Recognizes the Maven project |
| An API key for Anthropic in the vault, with a spending limit | The agent calls its model |
| Porelo plugin as a ZIP file | Installed in the test IDE by P2 |
| IntelliJ IDEA 2026.1 or newer, a JDK, and Xvfb | IDE surface for P2 |
| Terminal emulator, `ffmpeg`, and a fixed font | Recording and rendering (stages 3 to 5) |
| Access to a text-to-speech provider | Narration (stage 5) |
| Maven dependencies of the example in the local repository | Porelo reads the Java version from the parent POM; the IDE can open the project without a network connection |

**Rules:**

- The account is used only for tests. Its only real credential is the API key of the agent, which stays in the vault. The
  IDE's remote connection has no authentication, so no other people use the machine.
- The vault is unlocked without a time limit. A time limit can expire when a snapshot is restored.
- The first run on an account also builds the task image, which takes about a minute longer.
- Porelo and plugin come from builds that work together. Their commits appear in the report.
- Each IDE run starts with fresh configuration, system, and plugin directories.

**Preflight check:** the daemon responds, the vault is unlocked, the agent is installed and signed in, and nothing is left over
from earlier runs. For P2, also: the plugin ZIP exists, Xvfb is installed, and the IDE's remote port is free.

**Cleanup:** the task, the entry in `default`, the gate mirror, the checkout, and `origin`; for P2, also the IDE process
and its directories.

## 9. Build order

| Stage | Step | Done when |
|---|---|---|
| 1 | Minimal core: contract, runner, checkpoint, timeline events, `check`, `run` | A journey with sample modules passes and stops correctly |
| 1 | Example repository, CLI surface, readers, and the modules of P1 | **P1 passes in a clean run** |
| 1 | `resume` and `clean` | P1 resumes after a forced stop without starting a second task; cleanup leaves nothing behind |
| 1 | The modules of P0 | **P0 passes on a fresh PC, and P1 passes right after it** |
| 2 | IntelliJ surface: start the IDE, install the plugin, find controls | A test opens the project and the list of waiting pushes |
| 2 | The modules of P2 | **P2 passes in a clean run** |
| 3 | `present`: visible terminal, shared display, recording | **A plain video shows the complete workflow** |
| 4 | `render`: pointer, click marks, bubbles, zoom, chapters | **The video is understandable without sound** |
| 5 | Explanations, speech, pauses, subtitles | **The narrated video is finished** |

An HTML report and the nightly schedule follow after the pilot. They can also be built in parallel from stage 2 on.

The generic parts are created in the Provewalk repository. Porelo's modules, readers, journeys, explanations, and test data
live in `porelo-journeys`.

## 10. Acceptance criteria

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

## 11. To be verified

- **Where an approval in the IDE sends the work.** For a task started in a checkout, Porelo states that approved work goes
  back to that checkout as `porelo/<task>` and that it never reaches `origin`. One manual run through the plugin confirms
  this before P2 is built.
- **Opening and approving a review through IDE Starter.** So far, the IDE has been driven only with an empty list of
  pushes.
- **Opening the Maven project in a fresh IDE**, including the trust question and the Maven import.
- **Terminal and IDE on one display.** IDE Starter normally starts its own virtual display. If it cannot use a shared
  one, both are recorded separately and joined in the rendering.
- **Element positions from the IDE.** Pointer and zoom need the screen position of a component, including a row in a
  tree.
- **Voice quality**, especially the pronunciation of terms such as Porelo, Maven, and IntelliJ.
- **Duration.** Time limits are set after the first measured runs.

## 12. Next journeys

Once P1 and P2 are stable, these steps add the most with the least effort:

1. **Approve on `cli`** with `porelo approve`, which brings the change into the checkout.
2. **Reject in IntelliJ**, with the reason reaching the agent.
3. **A push that moves during the review**, which must not be approved unseen.
4. **Work with the agent in its own session** instead of giving it one request.
