package com.intellij.driver.model.transport;

import com.intellij.driver.model.LockSemantics;
import com.intellij.driver.model.OnDispatcher;
import com.intellij.driver.model.RdTarget;

/** Stands in for the type of the same name in an IDE, with the same constructor. */
public final class UtilityCall extends RemoteCall {

    private static final long serialVersionUID = 1;

    public UtilityCall(int session, String span, String plugin, OnDispatcher dispatcher, LockSemantics lock,
            String className, String methodName, RdTarget target, Object[] arguments) {
        super(className, methodName);
    }
}
