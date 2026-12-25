package com.example.notes;

import java.util.List;

/** What a person does with the notes. A second surface, such as a window, would be a second implementation. */
interface NotesSurface {

    void write(String note) throws Exception;

    void list() throws Exception;

    /** The notes that the last list has shown. */
    List<String> shown();
}
