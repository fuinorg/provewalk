package com.intellij.driver.model.transport;

import com.intellij.driver.model.LockSemantics;
import com.intellij.driver.model.OnDispatcher;

/** Stands in for the type of the same name in an IDE, with the same constructor. */
public final class RefCall extends RemoteCall {

    private static final long serialVersionUID = 1;

    public RefCall(int session, String span, String plugin, OnDispatcher dispatcher, LockSemantics lock,
            String className, String methodName, Object[] arguments, Ref object) {
        super(className, methodName);
    }
}
