package com.phonecraft.lua;

import com.phonecraft.libs.luaj.LuaClosure;
import com.phonecraft.libs.luaj.LuaFunction;
import com.phonecraft.libs.luaj.LuaValue;
import com.phonecraft.libs.luaj.Varargs;
import com.phonecraft.libs.luaj.lib.DebugLib;
import java.lang.management.ManagementFactory;

/** Stops a call into an app that takes too long or uses too much memory. The interpreter reports every instruction here. */
final class LuaLimits extends DebugLib {
    /** Longest text that a single library call may build. */
    static final int MAX_STRING = 1 << 20;
    private static final long MAX_BYTES_PER_CALL = 32L << 20;
    private static final int INSTRUCTIONS_PER_CHECK = 4;

    /** An Error rather than an exception, because pcall in a script catches exceptions and must not catch this. */
    static final class Stop extends Error {
        Stop(String message) {
            super(message, null, false, false);
        }
    }

    private static final com.sun.management.ThreadMXBean MEMORY =
            ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled() ? bean : null;

    /** The limits of the call that runs on each thread. The server tries out apps on a thread of its own. */
    private static final ThreadLocal<LuaLimits> CURRENT = new ThreadLocal<>();

    /** For library functions that can loop for long without running Lua instructions. */
    static void checkCurrent() {
        CURRENT.get().check();
    }

    private long deadline;
    private long maxAllocated;
    private int instructions;

    void begin(long nanos) {
        CURRENT.set(this);
        deadline = System.nanoTime() + nanos;
        maxAllocated = allocated() + MAX_BYTES_PER_CALL;
    }

    private void check() {
        if (System.nanoTime() - deadline > 0) {
            throw new Stop("the app took too long");
        }
        if (allocated() > maxAllocated) {
            throw new Stop("the app used too much memory");
        }
    }

    private static long allocated() {
        return MEMORY == null ? 0 : MEMORY.getCurrentThreadAllocatedBytes();
    }

    @Override
    public void onInstruction(int pc, Varargs varargs, int top) {
        if (++instructions % INSTRUCTIONS_PER_CHECK == 0) {
            check();
        }
    }

    @Override
    public void onCall(LuaFunction function) {}

    @Override
    public void onCall(LuaClosure closure, Varargs varargs, LuaValue[] stack) {}

    @Override
    public void onReturn() {}

    @Override
    public String traceback(int level) {
        return "";
    }
}
