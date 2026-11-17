package com.duban.app.board

import com.duban.app.board.LockBoardPolicy.Decision.LAUNCH
import com.duban.app.board.LockBoardPolicy.Decision.SKIP_ALREADY_SHOWING
import com.duban.app.board.LockBoardPolicy.Decision.SKIP_DISABLED
import com.duban.app.board.LockBoardPolicy.Decision.SKIP_NOT_LOCKED
import com.duban.app.board.LockBoardPolicy.Decision.SKIP_NO_OVERLAY_PERMISSION
import com.duban.app.board.LockBoardPolicy.onScreenOff
import com.duban.app.board.LockBoardPolicy.onScreenOn
import com.duban.app.board.LockBoardPolicy.shouldFinish
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockBoardPolicyTest {
    @Test
    fun screenOff_launchesWhenEnabledAndPermitted() =
        assertEquals(LAUNCH, onScreenOff(boardEnabled = true, canDrawOverlays = true, boardShowing = false))

    @Test
    fun screenOff_skipsWhenDisabled() = assertEquals(SKIP_DISABLED, onScreenOff(false, true, false))

    @Test
    fun screenOff_skipsWithoutOverlayPermission() =
        assertEquals(SKIP_NO_OVERLAY_PERMISSION, onScreenOff(true, false, false))

    @Test
    fun screenOff_skipsWhenAlreadyShowing() = assertEquals(SKIP_ALREADY_SHOWING, onScreenOff(true, true, true))

    @Test
    fun screenOn_launchesOnlyWhenLockedAndNotShowing() {
        assertEquals(LAUNCH, onScreenOn(true, true, keyguardLocked = true, boardShowing = false))
        assertEquals(SKIP_NOT_LOCKED, onScreenOn(true, true, keyguardLocked = false, boardShowing = false))
        assertEquals(SKIP_ALREADY_SHOWING, onScreenOn(true, true, keyguardLocked = true, boardShowing = true))
    }

    @Test
    fun disabledWinsOverEverything() = assertEquals(SKIP_DISABLED, onScreenOn(false, false, true, false))

    @Test
    fun finishesWheneverNotLocked() {
        assertTrue(shouldFinish(false))
        assertFalse(shouldFinish(true))
    }
}
