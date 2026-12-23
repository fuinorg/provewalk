package com.intellij.driver.model.transport;

import java.io.Serializable;

/** Stands in for the type of the same name in an IDE, with only what the stand-in reads. */
public abstract class RemoteCall implements Serializable {

    private static final long serialVersionUID = 1;

    private final String className;

    private final String methodName;

    RemoteCall(String className, String methodName) {
        this.className = className;
        this.methodName = methodName;
    }

    /** What is called. */
    public String called() {
        return className + "." + methodName;
    }
}
