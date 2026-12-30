package com.erc.log.helpers;

/**
 * The context a receiver hands to its work. The receiver's own (application) context is always
 * there; the cached AppContext is null in a process that started without RestLogInitProvider,
 * and DailyReceiver passed that null to enqueueWork.
 */
public final class ReceiverContext {

    private ReceiverContext() {
    }

    /** The receiver's application context, else its own context, never the cached one first. */
    public static <C> C forWork(C receiverApplication, C receiver, C cached) {
        if (receiverApplication != null) {
            return receiverApplication;
        }
        return receiver != null ? receiver : cached;
    }
}
