package androidx.test.uiautomator

import android.view.MotionEvent

object UiDeviceExt {

    /**
     * Fix for a UiDevice.click() method that discards taps that happen outside of the screen bounds.
     * The issue with the original method is that it was computing screen bounds incorrectly.
     */
    fun UiDevice.clickExt(x: Int, y: Int) {
        interactionController.clickNoSync(
            x, y
        )
    }

    /**
     * Exposes UiAutomator's package-private multi-pointer gesture injection. Each element of
     * [touches] is one finger's path (a [MotionEvent.PointerCoords] per gesture step); all arrays
     * must be the same length, as the controller steps every pointer in lockstep.
     */
    fun UiDevice.performMultiPointerGestureExt(touches: Array<Array<MotionEvent.PointerCoords>>): Boolean {
        return interactionController.performMultiPointerGesture(*touches)
    }

}