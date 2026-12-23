# 06 Operation

## 1. Test tiers

| Tier | Trigger | Content |
|---|---|---|
| Smoke | Every push to the main branch | One short journey on one machine, with stubs; target of 15 minutes or less |
| Nightly | Every night | A fixed set of main journeys and variants, always as clean runs |
| Weekly | Every weekend | Pairwise variants, real external services, long journeys |

Each project defines its own content and time budget.

## 2. Report

Each run reports:

- one line per module with status, duration, journey, and variant;
- for each module, whether its entry was found or repaired;
- whether it was a clean run;
- the commit of every product and of the journeys;
- the difference from the last passing run, including the commits in between;
- duration trends that reveal modules getting slower.

Output formats are HTML for people, JSON for tools, and JUnit XML for CI systems.

## 3. Classifying failures

The failing module shows where a problem became visible, not necessarily its cause. Every failure is classified before
it is assigned:

| Class | Meaning |
|---|---|
| Product | The product behaves incorrectly |
| Test | The module, reader, or journey is wrong |
| Environment | A machine, credential, or setup step failed |
| External service | A system outside the project failed |

The runner suggests a class where the evidence is clear, such as for a failed preflight check. A person or agent
confirms it.

**Retries:** Environment setup and connection attempts may be retried, and each retry is reported. Actions and outcomes
are never retried automatically.

**Quarantine:** An unreliable module can be quarantined with an owner and an end date. It keeps running and stays
visible in the report, but its failures do not fail the run. Quarantine ends automatically on the end date.

## 4. Cleanup

- Modules register every resource before they create it. `provewalk clean` removes them in reverse order. What cannot be
  removed stays registered, so that cleaning up can be repeated.
- Resources outside the machines, such as repositories or accounts, carry the run ID in their names.
- A separate cleanup job removes expired resources, even if a run crashed. It deletes only resources that carry
  Provewalk's marker.
- Rented machines have a fixed end time from the start.
- After a failed nightly run, the environment is kept for a limited time so that work can resume in the morning.

## 5. Security

- **Secrets** are resolved at runtime from a secret store and never written to checkpoints, reports, or command lines.
- **Logs and screenshots** can contain sensitive data. Known secret values are masked in text, and reports with
  screenshots are private by default.
- **Control interfaces** exist only in test builds and accept only local connections from the same user.
- **CI jobs with secrets** never run code from untrusted pull requests.
- **Test identities** have only the permissions they need and no access to production.

## 6. Ownership

| Part | Owner |
|---|---|
| Runner, environment, operation | The team that runs Provewalk |
| Modules for a surface | The team that owns that surface |
| Reader contracts, keys, component names | The product team that provides them |

A team that changes a contract also supplies the matching change for the journeys.
