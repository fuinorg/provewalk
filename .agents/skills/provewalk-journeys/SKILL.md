---
name: provewalk-journeys
description: How to write journeys and their modules with Provewalk - the feature file, the contract of entry, action and outcome, independent readers, results, cleanup, explanations for videos, and tests with stand-ins. Use before writing or changing a .feature file, a class with @Step, a reader or an explanation.
---

# provewalk-journeys

A journey is a Gherkin file, and each sentence calls one Java class, a module. This skill comes from
[Provewalk](https://github.com/fuinorg/provewalk). Change it there, never in a copy.

## The journey

- **A file has one scenario**, or one scenario outline whose examples are the variants. Provewalk only reads the notation.
  There is no Cucumber behind it, so there are no hooks, and tags have no effect.
- **A sentence says what a person does and why it matters to them**, not which button they press. A value is one word or
  stands in double quotes.
- **Look for a fitting module before you write a new one.** The list is in the project's implementation of
  `org.fuin.provewalk.core.Project`.
- **The surface is part of the sentence** (`... on cli`), when the same act is possible in more than one place.
- **After every change, `provewalk check <journey>`** finds unknown sentences, surfaces and explanations that no longer fit,
  without acting.

## The module

- **One module is one meaningful act of one person on one surface.** Split a long sequence, so that a stop costs little.
- **It keeps no state.** What a later module needs goes through `context.saveResult`. That is written to the checkpoint, so it
  is never a secret. A module that occurs more than once in a journey puts a parameter into the name. A module
  cannot read what it saved itself with `context.result`; that is for later ones.
- **`entry` reads what must be true before**, and never repairs it. A wrong start may be a fault of the product.
- **`act` does one thing and judges nothing.** It throws if it could not act.
- **`outcome` is read by somebody else than who acted**: what was clicked in a window is read through a command or an API.
  What a surface shows is compared with such a reader.
- **`lasting` is still true later in the journey, `temporary` is used up or changed by a later step.** A resumed run checks
  the lasting ones again and goes back to the first that is gone, where it acts again. So a wrong `lasting` repeats work.
- **Compare values with `Condition.equal`.** It says what was expected and what was found; a condition that is only true or
  false says little when it fails.
- **Wait for a state, never for a time**: `outcome(...).within(limit)`. Without `within`, it is read once. The limit comes from
  a measured run, and the code says so. A reading that throws the same error ten times in a row ends the wait at once, so a
  reader returns "not there yet" as a value and never as an exception.
- **Ask the product for its state** instead of looking for a text on its screen. If it cannot tell, that is a wish to the
  product.
- **`context.creates(type, name)` comes before anything is created**, after the entry has shown that it does not exist.
  Every type has a cleaner, which also succeeds when the thing is already gone.
- **`repeatable` is true only if acting twice does no harm.** Otherwise a resumed run stops there and
  leaves the decision to a person.

The whole contract with an example is in [Modules](https://github.com/fuinorg/provewalk/blob/main/doc/03-modules.md).

## Explanations

- **`<journey>.explain.<language>.yaml` names the `journey` and a `title` and repeats every sentence in the same
  order**, with a `bubble` of a few words and
  `speech` of one to three sentences that say why. A changed sentence needs a look at its explanation in every language.
- **They are checked before `present` starts and need no new recording** when only they change.
- Details are in [Walkthrough Videos](https://github.com/fuinorg/provewalk/blob/main/doc/09-walkthrough-videos.md).

## Tests

- **The tests of a project replace the product with small stand-ins** and prove the modules, not the product. Say so, and
  say that a journey works only after it ran against the real product.
- **For each outcome there is a test in which the product does the wrong thing** and the journey notices it.
- **A stand-in behaves as the real product was seen to**, with its delays: one that is ready at once hides a missing wait.
