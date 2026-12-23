# 02 Surfaces and Environment

## 1. Surfaces

A surface is the way a person, or an agent acting for a person, performs an action. A module states which surfaces it
supports, and the journey picks one.

| Surface | How Provewalk operates it |
|---|---|
| `cli` | Runs commands locally or over SSH; reads output and exit code |
| `web` | Drives a browser |
| `desktop` | Drives the running app through a small control interface in a test build (07, section 4) |
| `ide` | Starts a real IDE with the plugin under test and drives its UI |
| `api` | Calls HTTP or RPC endpoints |
| `mcp` | Calls MCP tools |

Projects can add surfaces as plugins.

## 2. Readers

A reader reports state without changing it, such as a CLI command with JSON output, an API call, or a database query.

- **A surface never confirms its own action.** If the desktop app approved a document, the outcome is read through the
  API or CLI.
- **What a surface displays is also tested**, by comparing it with a reader (03, section 3).
- **Readers return typed values**, not loose field names. If a field is renamed, there is one place to fix.
- **Products test their side of the contract.** JSON output, element keys, and component names used by journeys are
  covered by contract tests in the product repository, so a breaking change fails there before it reaches a journey.

When the only available reader uses the same interface as the action, the module says so, and the report marks the
outcome as not independently verified.

## 3. Roles, identities, and services

Journeys use names. The environment binds them to real things.

| Concept | Examples |
|---|---|
| **Role**: a machine | `workstation`, `server`, `second-workstation` |
| **Identity**: who acts | `author`, `approver`, `administrator` |
| **Service**: an external or shared system | `mail`, `code-host`, `identity-provider` |

A service can be bound to a real instance or a stub. Because services are parameters, the same module works with both.

**Stubs follow a script.** A stub that stands in for an active participant, such as an AI agent or an external worker,
receives a list of actions for each task: deliver, ask, finish, or hang. A new module then needs a new script, not a
new stub.

## 4. Environment description

The environment is described in one file that all modules read:

```json
{
  "machines": {
    "workstation": {"host": "vm-1", "snapshot": "ready"},
    "server": {"host": "vm-2", "snapshot": "ready"}
  },
  "builds": {
    "server-app": {"version": "2.4.0-SNAPSHOT", "commit": "<commit>"},
    "desktop-app": {"version": "2.4.0-SNAPSHOT", "commit": "<commit>"}
  },
  "identities": {
    "author": {"credential": "test-author"},
    "approver": {"credential": "test-approver"}
  },
  "services": {"mail": {"kind": "stub"}},
  "scratch": {"prefix": "pw-<run-id>"}
}
```

Credentials are references to a secret store. Secret values never appear in this file, a checkpoint, or a report.

## 5. Preparing the environment

1. **Build once, snapshot, restore.** Machines are set up once per set of builds. Runs start by restoring the
   snapshot. Projects without virtual machines can use containers or a setup script behind the same interface.
2. **Run a preflight check.** Before the first journey module, Provewalk checks connections, clocks, credentials and
   their remaining lifetime, disk space, installed builds, and service health. A failure here is an environment
   failure, never a product failure.
3. **Reset everything that depends on time.** Restoring a snapshot makes the clock jump, which can expire sessions,
   timers, tokens, and certificates. The preflight check detects this, and the setup renews what has expired.
4. **Create nothing before the entry is checked.** A run that fails before its first module leaves nothing behind.
