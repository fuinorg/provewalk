package org.fuin.provewalk.surface.intellij;

import com.intellij.driver.model.transport.Ref;
import com.intellij.driver.model.transport.RefList;
import com.intellij.driver.model.transport.RemoteCall;
import com.intellij.driver.model.transport.RemoteCallResult;
import java.awt.IllegalComponentStateException;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import javax.management.ObjectName;
import javax.management.StandardMBean;

/** A process that answers like an IDE under remote control but shows nothing. */
public final class StandInIde {

    /** What the remote control calls. */
    public interface Invoker {

        /** Whether it takes calls. */
        boolean isApplicationInitialized();

        /** Begins a session. */
        int newSession();

        /** Ends a session. */
        void cleanup(int session);

        /** Ends the IDE. */
        void exit();

        /** Calls a method. */
        RemoteCallResult invoke(RemoteCall call);
    }

    private StandInIde() {
    }

    /** @param arguments The toolkit it claims to use, and {@code stuck} if it does not end when asked to. */
    public static void main(String[] arguments) throws Exception {
        ManagementFactory.getPlatformMBeanServer().registerMBean(
                new StandardMBean(new Answers(arguments[0], arguments[1].equals("stuck")), Invoker.class),
                new ObjectName("com.intellij.driver:type=Invoker"));
        new CountDownLatch(1).await();
    }

    private record Answers(String toolkit, boolean stuck) implements Invoker {

        @Override
        public boolean isApplicationInitialized() {
            return true;
        }

        @Override
        public int newSession() {
            return 1;
        }

        @Override
        public void cleanup(int session) {
            // Nothing is kept.
        }

        @Override
        public void exit() {
            if (stuck) {
                throw new IllegalStateException("a question is open");
            }
            // The answer still reaches the caller.
            new Thread(() -> System.exit(0)).start();
        }

        @Override
        public RemoteCallResult invoke(RemoteCall call) {
            if (call.called().equals("java.awt.Toolkit.getDefaultToolkit")) {
                return new RemoteCallResult(new Ref(toolkit));
            }
            if (call.called().endsWith("SwingHierarchyService.getSwingHierarchyAsDOM")) {
                return new RemoteCallResult("<html><div class=\"Question\" classhierarchy=\"x -&gt; java.awt.Dialog\" "
                        + "visible=\"true\" title=\"Sure?\"><div name=\"yes\" visible_text=\"Yes\"/></div></html>");
            }
            if (call.called().endsWith("XpathSearcher.new")) {
                return new RemoteCallResult(new Ref("searcher"));
            }
            if (call.called().endsWith("XpathSearcher.findComponents")) {
                return new RemoteCallResult(new RefList(List.of(new Ref("a button of a dialog that is closing"))));
            }
            if (call.called().equals("java.awt.Component.isShowing")) {
                return new RemoteCallResult(true);
            }
            if (call.called().equals("java.awt.Component.getLocationOnScreen")) {
                // The dialog has closed since the call before. This is how IntelliJ IDEA passes the failure on.
                throw new RuntimeException(new IllegalComponentStateException("component must be showing on the screen"));
            }
            throw new IllegalArgumentException("unexpected: " + call.called());
        }
    }
}
