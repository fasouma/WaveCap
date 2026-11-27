package com.example.util

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataOutputStream

data class RootGrantResult(
    val success: Boolean,
    val projectMediaAllowed: Boolean,
    val message: String
)

object RootPrivilegeManager {

    private const val OP_PROJECT_MEDIA = "android:project_media"

    /**
     * Checks whether Android's AppOpsManager already allows PROJECT_MEDIA for this package.
     * When allowed via root or ADB, MediaProjectionManager automatically grants capture tokens
     * without displaying the interactive screen-capture confirmation dialog.
     */
    fun isProjectMediaAppOpAllowed(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = appOps.unsafeCheckOpNoThrow(
                OP_PROJECT_MEDIA,
                Process.myUid(),
                context.packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun buildAdbGrantCommand(packageName: String): String {
        return "adb shell appops set $packageName PROJECT_MEDIA allow"
    }

    /**
     * Requests one-time root (`su`) access to permanently enable `PROJECT_MEDIA`,
     * `RECORD_AUDIO`, and `SYSTEM_ALERT_WINDOW` in Android's AppOps table for this app.
     */
    suspend fun grantPermanentCaptureViaRoot(context: Context): RootGrantResult = withContext(Dispatchers.IO) {
        val pkg = context.packageName
        runCatching {
            val process = Runtime.getRuntime().exec("su")
            DataOutputStream(process.outputStream).use { os ->
                os.writeBytes("appops set $pkg PROJECT_MEDIA allow\n")
                os.writeBytes("cmd appops set $pkg PROJECT_MEDIA allow\n")
                os.writeBytes("appops set $pkg RECORD_AUDIO allow\n")
                os.writeBytes("appops set $pkg SYSTEM_ALERT_WINDOW allow\n")
                os.writeBytes("pm grant $pkg android.permission.RECORD_AUDIO\n")
                os.writeBytes("exit\n")
                os.flush()
            }
            val exitCode = process.waitFor()
            val allowedNow = isProjectMediaAppOpAllowed(context)
            if (exitCode == 0 || allowedNow) {
                RootGrantResult(
                    success = true,
                    projectMediaAllowed = true,
                    message = "Root grant succeeded! PROJECT_MEDIA is now permanently allowed."
                )
            } else {
                RootGrantResult(
                    success = false,
                    projectMediaAllowed = false,
                    message = "Root access was denied or su binary was not found (exit $exitCode)."
                )
            }
        }.getOrElse { err ->
            val allowedNow = isProjectMediaAppOpAllowed(context)
            RootGrantResult(
                success = allowedNow,
                projectMediaAllowed = allowedNow,
                message = "Root binary (su) not available on this device: ${err.localizedMessage ?: "No root"}"
            )
        }
    }
}
