---
name: provewalk-runs
description: How to run journeys with Provewalk - check, run, resume, clean, present and render, finding the cause of a stop, running at night, and what counts as proof. Use before starting, resuming or cleaning up a run, when a journey stopped, or when a video is made.
---

# provewalk-runs

This skill comes from [Provewalk](https://github.com/fuinorg/provewalk). Change it there, never in a copy.

## Before a run

- **A journey acts for real**: it creates, installs and approves. Run it only in an account or on a machine that is used
  for nothing else, never in the account of the person you work for.
- **Read the README of the project** for what the account needs, and run `provewalk check <journey>` first.
- **A real external service or an AI model costs money.** Say so before the first run.

## Commands

| Command | What it does |
|---|---|
| `provewalk check <journey>` | Validates the journey and its explanations, without acting |
| `provewalk run <journey>` | Runs the variants from the beginning, up to the first that stops |
| `provewalk resume <run>` | Continues a stopped run where it ended |
| `provewalk clean <run>` | Removes everything the run created |
| `provewalk present <journey>` | Runs it at the pace of a viewer, visibly in this terminal |
| `provewalk render <run> [<journey>]` | Makes the videos of a recorded run |

`<journey>` is a feature file and `<run>` the bare name of a folder below `runs` in the current directory, without
`runs/`. The exit code is 0 when everything passed, 1 when a module, a cleanup or a video failed, and 2 when nothing was done because the call or the journey is not valid. There
are no other commands: some documents also describe what is planned.

## When a run stops

1. **Change nothing yet.** What the journey created is still there, and `clean` would remove the evidence. Only what the
   run itself had open, such as an IDE or a window, is closed.
2. **Read `runs/<run>/checkpoint.json`**: `stopped` names the module, the phase and the reason with the expected and the
   actual value. `timeline.jsonl` beside it says what happened when, and `terminal.txt` has the last text of the terminal if a
   module used one. It may show whatever a command printed.
3. **Find out where the cause lies**: in the product, in the module, in the environment or in a service outside. The step
   that failed is where it was noticed, not always where it began. Look at the product's real state with its own commands.
4. **Fix the cause at its place.** A module never works around a fault of the product; that is reported to the product.
5. **`provewalk resume <run>`** goes on at the stopped module, or earlier if a lasting outcome is gone. It refuses if the sentences before that point have changed.
   If the act may already have happened, it checks the outcome first.
6. **Clean up when the cause is known**, with `provewalk clean <run>`. What could not be removed stays registered, so call it
   again.

## What counts as proof

- **Only a run from the beginning to the end, on a fresh environment, is proof.** A resumed run helps to find faults, and a
  presentation has another timing.
- **A run is reported with its journey, the versions of the product and its result**, a stop with its step, what was
  expected and what was found.
- **A step is never repeated until it passes.** A journey that fails now and then has found something.

## Every night

- **Each run starts on a fresh machine or account** and runs the main journeys with the newest published product.
- **Journeys that build on each other run in order and stop at the first that fails.** Independent ones run apart, so that
  one failure does not hide another.
- **The folder `runs` is kept with the run**, also when it failed, and is checked for secrets before it is published.

## Videos

- **`present` does not record the terminal**, only the screen of an IDE or a window. How to record it, where the files go and what `render` needs is in the
  [README of the video module](https://github.com/fuinorg/provewalk/blob/main/video/README.md).
- **One recording serves all languages.** After a changed explanation, call only `render`.
- **The key of the speech provider goes in through the environment**, read from where it is stored.
- **A person watches every video before it is published**, also for names, tokens and private paths in the picture.
