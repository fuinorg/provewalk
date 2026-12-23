# 01 Purpose and Scope

## 1. The problem

Important user journeys often cross several programs, machines, and accounts. Teams tend to check them by hand or with
one large script per journey. Both approaches share the same weaknesses:

- **The environment is expensive.** Every journey sets up machines, accounts, services, and test data in its own way,
  and many failures come from that setup rather than from the product.
- **A failure costs the whole run.** Without a common way to resume, a fix near the end means starting over.
- **Building blocks are not shared.** The same action is rewritten for each journey, language, and interface.
- **Tests confirm themselves.** A test that clicks a button and then trusts the message on the same screen can miss
  the fact that nothing happened.

## 2. What Provewalk provides

| Need | Answer |
|---|---|
| Reuse across journeys | Modules with a fixed contract |
| The same action through different interfaces | Surface as a parameter |
| Trustworthy results | Readers that are independent of the acting surface |
| Repeatable setup | One environment description, restored from snapshots |
| Short repair cycles | Checkpoints and resume |
| Demonstrations that stay up to date | Narrated videos generated from the same journeys |
| Use in any project | A product-neutral core with plugins |

## 3. What journeys prove

Journeys prove **interaction**: that programs, machines, and real interfaces work together the way a person uses them.
They are the most expensive level of testing, so they stay few and focused.

| Level | Proves |
|---|---|
| Unit and component tests | Rules, calculations, edge cases |
| Acceptance tests of one program | Commands, refusals, error messages, permissions |
| UI tests against a fake backend | Screen states and layout |
| **Provewalk journeys** | Complete workflows across process and machine boundaries, through real interfaces |

A case belongs in a journey only if no cheaper level can prove it.

## 4. Who it is for

Provewalk fits products with at least one of these traits:

- several user interfaces for the same action;
- workflows that cross programs, machines, or people;
- long-running workflows in which a restart is expensive.

A single web application with short, independent scenarios is usually served well enough by a browser testing tool
alone.

## 5. Out of scope

- Replacing unit, component, or acceptance tests
- Load and performance testing
- Recording clicks and replaying them
- Managing manual test cases
- Windows and macOS as machines under test in the first version; Linux comes first
