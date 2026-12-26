package com.intellij.driver.model.transport;

import java.io.Serializable;
import java.util.List;

/** Stands in for the type of the same name in an IDE. */
public record RefList(List<Ref> items) implements Serializable {
}
