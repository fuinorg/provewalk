package com.intellij.driver.model.transport;

import java.io.Serializable;

/** Stands in for the type of the same name in an IDE. */
public record RemoteCallResult(Object value) implements Serializable {
}
