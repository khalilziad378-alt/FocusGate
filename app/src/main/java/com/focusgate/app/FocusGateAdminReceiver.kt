package com.focusgate.app

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Optional uninstall-friction layer.
 *
 * Android still lets the device owner deactivate this administrator in system
 * settings. The receiver intentionally requests no device-control policies.
 */
class FocusGateAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "تعطيل حماية FocusGate سيجعل إزالة التطبيق أسهل. أوقفها فقط عندما تقصد ذلك."
    }
}
