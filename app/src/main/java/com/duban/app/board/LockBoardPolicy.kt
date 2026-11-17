package com.duban.app.board

/** Decides when the lock screen board is brought up and when it must get out of the way. */
object LockBoardPolicy {
    enum class Decision { LAUNCH, SKIP_DISABLED, SKIP_NO_OVERLAY_PERMISSION, SKIP_NOT_LOCKED, SKIP_ALREADY_SHOWING }

    fun onScreenOff(boardEnabled: Boolean, canDrawOverlays: Boolean, boardShowing: Boolean): Decision = when {
        !boardEnabled -> Decision.SKIP_DISABLED
        !canDrawOverlays -> Decision.SKIP_NO_OVERLAY_PERMISSION
        boardShowing -> Decision.SKIP_ALREADY_SHOWING
        else -> Decision.LAUNCH
    }

    fun onScreenOn(
        boardEnabled: Boolean,
        canDrawOverlays: Boolean,
        keyguardLocked: Boolean,
        boardShowing: Boolean,
    ): Decision = when {
        !boardEnabled -> Decision.SKIP_DISABLED
        !canDrawOverlays -> Decision.SKIP_NO_OVERLAY_PERMISSION
        !keyguardLocked -> Decision.SKIP_NOT_LOCKED
        boardShowing -> Decision.SKIP_ALREADY_SHOWING
        else -> Decision.LAUNCH
    }

    /** The board only belongs on a locked device. */
    fun shouldFinish(keyguardLocked: Boolean): Boolean = !keyguardLocked
}
