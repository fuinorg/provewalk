package com.intellij.driver.model.transport;

import com.intellij.driver.model.LockSemantics;
import com.intellij.driver.model.OnDispatcher;
import com.intellij.driver.model.RdTarget;

/** Stands in for the type of the same name in an IDE, with the same constructor. */
public final class ServiceCall extends RemoteCall {

    private static final long serialVersionUID = 1;

    public ServiceCall(int session, String span, String plugin, OnDispatcher dispatcher, LockSemantics lock,
            String className, String methodName, Object[] arguments, Ref project, String service, RdTarget target) {
        super(className, methodName);
    }
}
