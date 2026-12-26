# 05 Runner and Resume

## 1. Execution

The runner:

1. reads the journey and the environment description and validates both;
2. restores the environment and runs the preflight check, unless it is resuming;
3. runs each module: check entry, act, verify outcome;
4. writes timeline events, and saves a checkpoint and a report line after each passing module;
5. stops at the first module that fails.

Proposed commands:

```text
provewalk check  <journey>          Validate without acting
provewalk run    <journey>          Start from a fresh environment
provewalk resume <run-id>           Continue at the stopped module
provewalk status <run-id>           Show progress and the reason for a stop
provewalk clean  <run-id>           Remove everything the run created
provewalk present <journey>         Run at presentation speed and record it
provewalk render <run-id>           Create the videos from the recording
```

## 2. Stopping

When a module fails:

- **Nothing is cleaned up.** Machines and applications stay as they are for diagnosis.
- **The report explains the stop.** It contains the module, its parameters, expected and actual values, recent logs,
  and a screenshot if a graphical surface was involved.
- **The runner sends a notification** to the configured channel and repeats it while the run is on hold.
- **Interactive runs wait; unattended runs exit.** Both can be resumed as long as the environment exists.

## 3. Checkpoint

```json
{
  "run": "20260102-201500-approve-document-web",
  "journey": "approve-document",
  "variant": {"surface": "web"},
  "status": "STOPPED",
  "completed": [
    {"module": "create-document", "step": "author creates document \"report\" on cli", "results": {"document": "D-17"}},
    {"module": "submit-document", "step": "author submits \"report\" on cli", "results": {}}
  ],
  "stopped": {
    "module": "approve-document",
    "step": "approver approves \"report\" on web",
    "phase": "OUTCOME",
    "reason": "document status: expected APPROVED but was WAITING",
    "results": {}
  }
}
```

While a module runs, `current` takes the place of `stopped`. It contains the module, the phase, and the results saved
so far. The `phase` is saved before the runner enters it, and a result is saved at once. After a crash, the runner
therefore knows whether an action may already have happened and what it created.

The checkpoint also names the feature file, what the run created, and whether it was resumed.

Each run has its own directory with `checkpoint.json` and `timeline.jsonl`. If the run stops, `terminal.txt` beside them has the
last text of the terminal, if a module used one: the last command and the end of what it wrote. A line that
was drawn again and again is there once, as it was drawn last, and a progress bar at the edge of the screen not at all.
`present` keeps only the command itself if it ran without a dialog, because its output goes straight to the visible terminal.
The text may show whatever the command printed. A secret that a surface typed is replaced where it appears as it was typed.
A resumed run removes the file.

A lock in the directory prevents a run that is still active from being resumed or cleaned up. The same holds while a process
that the run started is alive, because it can outlive a crashed runner.

## 4. Resuming after a fix

1. **Install only what changed.** The environment is not reset. If installing a build restarts a service, the report
   says so.
2. **Recheck completed work.** The runner reads the lasting outcomes of all completed modules again. If one no longer
   holds, the run resumes from that module. The environment is never rebuilt: if a lasting outcome of an environment
   module is gone, the runner refuses to resume until it is restored.
3. **Do not repeat a completed action.** If the stopped module may already have acted, the runner checks its outcome
   first. If the outcome holds, the module passes without acting again. If it does not hold, only a module that declares
   itself repeatable acts again, and only if its entry holds. Otherwise the runner stops and asks for a decision: complete
   the action by hand and resume, or clean up and start over.
4. **Continue at the stopped module** in repair mode, using saved results from earlier modules.
5. **Rewind when a time-bound entry is gone.** The module names the module to return to, and everything from there
   runs again. Each module may trigger only one rewind per run. A second one stops the run and prevents an endless
   loop.

Checking the actual state is more reliable than comparing file or package hashes: it also detects restarted services,
expired timers, and manual changes.

**Only a clean run counts as acceptance.** Resuming is a tool for finding and fixing problems. The report clearly
marks any run that was resumed or repaired.

## 5. Checkpoints for shared beginnings

The checkpoint of a shared beginning is kept until every variant that uses it has passed. If one variant stops, the
others can still use the shared work.

## 6. Parallel runs

Journeys run in parallel only on separate environments. Two journeys on the same machines would share clocks, services,
and accounts. The runner locks an environment for the duration of a run.
