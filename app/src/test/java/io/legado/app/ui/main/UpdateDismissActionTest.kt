package io.legado.app.ui.main

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateDismissActionTest {
    @Test fun downloadingOrVerifyingOnlyHidesSheet() {
        for (progress in listOf(0, 40, 100)) {
            assertEquals(UpdateDismissAction.HIDE, updateDismissAction(false, progress, false, false))
            assertEquals(UpdateDismissAction.HIDE, updateDismissAction(false, progress, false, true))
        }
    }

    @Test fun finishedDownloadRemainsAvailableForInstallation() {
        assertEquals(UpdateDismissAction.HIDE, updateDismissAction(false, -1, true, false))
        assertEquals(UpdateDismissAction.HIDE, updateDismissAction(false, -1, true, true))
    }

    @Test fun checkingContinuesWhenSheetCloses() {
        assertEquals(UpdateDismissAction.HIDE, updateDismissAction(true, -1, false, false))
    }

    @Test fun idleOfferRetainsLaterAndIgnoreBehavior() {
        assertEquals(UpdateDismissAction.LATER, updateDismissAction(false, -1, false, false))
        assertEquals(UpdateDismissAction.IGNORE, updateDismissAction(false, -1, false, true))
    }
}
