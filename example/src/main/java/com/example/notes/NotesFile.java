package com.example.notes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Reads the notes without the program under test: a program never confirms its own work. */
final class NotesFile {

    static final Path FILE = Path.of("notes.txt");

    List<String> notes() throws IOException {
        return Files.exists(FILE) ? Files.readAllLines(FILE) : List.of();
    }
}
