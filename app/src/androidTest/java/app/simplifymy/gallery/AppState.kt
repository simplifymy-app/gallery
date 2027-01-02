package app.simplifymy.gallery

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern

object AppState {

    fun reset(context: Context) {
        context.deleteDatabase("gallery.db")
        context.getSharedPreferences("vault_lock", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.noBackupFilesDir, "vault").deleteRecursively()
    }
}

object MediaManagement {

    fun set(context: Context, allowed: Boolean) {
        val mode = if (allowed) "allow" else "default"
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .executeShellCommand("appops set --uid ${context.packageName} MANAGE_MEDIA $mode")
    }
}

object SystemDialog {

    private val POSITIVE = Pattern.compile("(?i)^(allow|move to trash|move|delete|modify|ok)$")

    fun confirm(timeoutMs: Long = 10_000) {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val button = device.wait(Until.findObject(By.res("android", "button1")), timeoutMs)
            ?: device.wait(Until.findObject(By.text(POSITIVE).clickable(true)), 2_000)
            ?: error("No system confirmation dialog appeared")
        button.click()
    }
}
