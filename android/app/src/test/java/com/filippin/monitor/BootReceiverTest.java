package com.filippin.monitor;

import static org.junit.Assert.*;

import org.junit.Test;

public class BootReceiverTest {

    @Test
    public void shouldRestoreOnAction_requiresActiveSessionAndBootOrReplaceAction() {
        assertTrue(BootReceiver.shouldRestoreOnAction("android.intent.action.BOOT_COMPLETED", true));
        assertTrue(BootReceiver.shouldRestoreOnAction("android.intent.action.MY_PACKAGE_REPLACED", true));

        assertFalse(BootReceiver.shouldRestoreOnAction("android.intent.action.BOOT_COMPLETED", false));
        assertFalse(BootReceiver.shouldRestoreOnAction("android.intent.action.MY_PACKAGE_REPLACED", false));
        assertFalse(BootReceiver.shouldRestoreOnAction("android.intent.action.AIRPLANE_MODE", true));
        assertFalse(BootReceiver.shouldRestoreOnAction(null, true));
    }
}
