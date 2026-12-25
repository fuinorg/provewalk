# Example: notes

A small project that tests a program with [Provewalk](../README.md) and makes a narrated video of it. Copy this folder to begin
with your own. [Getting started](../doc/getting-started.md) leads through it step by step.

## What belongs to whom

| Part | What it is |
|---|---|
| [`notes`](notes) | **The software under test**, a tiny program that keeps notes in a file. Your own takes its place. |
| [`journeys`](journeys) | **What a person does with it**, and what the narrator says |
| [`src`](src/main/java/com/example/notes) | **The code behind the sentences**, written for this software |
| [`provewalk`](provewalk) | A script that starts **the tool** with this code. The tool itself comes as a library through [`pom.xml`](pom.xml). |

## How it works

`./provewalk run journeys/keep-notes.feature` plays the journey. For the sentence *the person writes the note "Buy milk" on
cli*, this happens:

1. Provewalk finds [`WriteNote`](src/main/java/com/example/notes/WriteNote.java), whose `@Step` fits the sentence.
2. `WriteNote` checks that the note does not exist yet.
3. [`CliNotes`](src/main/java/com/example/notes/CliNotes.java) runs `./notes add 'Buy milk'` as a person would.
4. [`NotesFile`](src/main/java/com/example/notes/NotesFile.java) reads the file, without the program, and finds the note there.
5. Provewalk saves the progress and goes on with the next sentence.

The last sentence, *the note "Buy milk" is still there*, would stop if a new note replaced the old ones.
