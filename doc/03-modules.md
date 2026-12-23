# 03 Modules

## 1. The contract

| Part | Rule |
|---|---|
| **Name and parameters** | A readable sentence, such as `{identity} approves {document} on {surface}` |
| **Entry** | Read, never assumed. If it is missing, the module follows the run mode (section 4). |
| **Action** | One meaningful action by one person on one surface |
| **Outcome** | Verified with a time limit; at least one check is required |
| **Results** | Named values for later modules, such as an ID or a URL; saved in the checkpoint |
| **Created resources** | Registered for cleanup before they are created |
| **Repeatable** | Whether a resumed run may act again when the outcome is missing and the entry holds; by default it may not |
| **Time-bound entry** | If the entry exists only for a while, the module names the module to rewind to when it is gone |

## 2. Kinds of modules

| Kind | Purpose | Example |
|---|---|---|
| Action | A person does something | Approve a document |
| Wait | Something happens without a person | A background job finishes |
| Environment | Prepare, check, or clean up | Restore a snapshot |
| Disruption | Something goes wrong on purpose | Restart the server during a job |

The code does not distinguish disruptions yet; no journey has one.

Modules can use **submodules** to reach a starting point, such as opening a project or scrolling to a control. Long
sequences are split into several modules so that a stop does not cost half a journey.

## 3. Outcomes

Every outcome is described along two dimensions.

**What is verified**

| Type | Expected value comes from | Actual value comes from |
|---|---|---|
| World state | The journey | An independent reader |
| Display | An independent reader | The surface |

A display check catches an interface that shows incorrect data even though the underlying state is correct.
The code does not mark display checks yet; no journey has one.

**How long it holds**

| Type | Meaning | Example |
|---|---|---|
| Lasting | Still true later in the journey | The document exists |
| Transient | Consumed or changed by a later module | The document is waiting for approval |

The runner checks lasting outcomes again before it resumes (05, section 4).

## 4. Missing entries

Silently repairing a missing entry can hide a product defect. For example, if a restarted app opens the wrong project
and the next module simply selects the right one, the defect goes unnoticed. The run mode therefore decides:

| Mode | Used for | When an entry is missing |
|---|---|---|
| **Strict** | Clean runs, nightly runs, acceptance | The module fails |
| **Repair** | Resuming after a stop | The module may establish the entry; the report states what it did |

Navigation that a person would also do is part of a module's action and is allowed in both modes. When a module tests
restored state, such as the last open project after a restart, repair is always off.

## 5. Waiting

- Modules wait for a condition, never for a fixed amount of time.
- Time limits are based on measured runs, and their source is documented in the code.
- Waiting happens as close to the application as possible, which avoids race conditions and network round trips.
- During a long wait, the runner writes a progress line about once a minute.

## 6. Example module

```java
@Step(value = "{identity} approves {document} on {surface}", surface = ApprovalSurface.class)
public final class ApproveDocument implements Module {

    @Override
    public Entry entry(Context context) {
        return Entry.require(Condition.equal("document status", Status.WAITING, () -> status(context)));
    }

    @Override
    public void act(Context context) {
        context.surface(ApprovalSurface.class).approve(context.value("document"));
    }

    @Override
    public Outcome outcome(Context context) {
        return Outcome.lasting(Condition.equal("document status", Status.APPROVED, () -> status(context)))
                .within(Duration.ofSeconds(30));
    }

    private static Status status(Context context) {
        return context.reader(Documents.class).status(context.value("document"));
    }
}
```

- `ApprovalSurface` has one implementation per supported surface. The entry and outcome stay the same for all of them.
- `Condition.equal` reports the expected and the actual value. `Outcome.temporary` describes a transient outcome.
- Without `within`, an outcome is read exactly once.
- `context.saveResult` saves a named value, and `context.result` reads one from an earlier module. A name belongs to
  the module that saves it first.
- The class name identifies the module in checkpoints and timelines: `ApproveDocument` becomes `approve-document`.
