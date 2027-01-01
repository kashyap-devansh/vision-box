package io.github.kashyapdevansh.swapnaut

import android.util.Log

/* Trying things over the cable (made-up calls, a grid in place of the camera, pages of your choice), and the numbers in the log: how you
   move, where the windows are, how each pinch went. Only after this on a computer the phone trusts, until the phone restarts:
   adb shell setprop log.tag.Swapnaut VERBOSE
   No other app can do that: for them, and for everybody else, none of it is there. */
object Tests { val on get() = Log.isLoggable("Swapnaut", Log.VERBOSE) }
