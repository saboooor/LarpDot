package ca.saboor.larpdot.notification

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import ca.saboor.larpdot.R

internal object NotificationActionUnlock {
    private const val REQUEST_ID = "request_id"
    private val handler = Handler(Looper.getMainLooper())
    private var nextId = 0L
    private var pending: Request? = null

    internal data class Request(val id: Long, val action: () -> Unit, var started: Boolean = false)

    fun isLocked(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.let { it.isKeyguardLocked || it.isDeviceLocked } ?: true

    fun run(context: Context, action: () -> Unit) {
        if (!isLocked(context)) {
            action()
            return
        }
        if (pending != null) return
        val app = context.applicationContext
        val request = Request(++nextId, action)
        pending = request
        val intent = Intent(app, NotificationUnlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(REQUEST_ID, request.id)
        if (runCatching { app.startActivity(intent) }.isFailure) {
            finish(request)
            showUnlockMessage(app)
            return
        }
        // Android may reject a background launch without throwing.
        handler.postDelayed({
            if (pending === request && !request.started) {
                finish(request)
                showUnlockMessage(app)
            }
        }, 5_000)
    }

    fun start(intent: Intent): Request? =
        pending?.takeIf { !it.started && it.id == intent.getLongExtra(REQUEST_ID, -1) }?.also { it.started = true }

    fun finish(request: Request) {
        if (pending === request) pending = null
    }

    fun showUnlockMessage(context: Context) {
        Toast.makeText(context, R.string.notification_action_unlock_required, Toast.LENGTH_SHORT).show()
    }
}

/** Hosts the system credential prompt for gestures that originate in an overlay window. */
class NotificationUnlockActivity : Activity() {
    private var request: NotificationActionUnlock.Request? = null
    private var prompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        request = NotificationActionUnlock.start(intent)
        if (request == null) {
            finish()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        // Wait for the show-when-locked transition, which would otherwise cancel the credential prompt.
        val selected = request ?: return
        if (prompted || isFinishing) return
        prompted = true
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null) {
            NotificationActionUnlock.showUnlockMessage(this)
            finish()
            return
        }
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() {
                if (isFinishing || isDestroyed) return
                NotificationActionUnlock.finish(selected)
                if (!keyguard.isDeviceLocked) selected.action()
                finish()
            }

            override fun onDismissCancelled() = finish()

            override fun onDismissError() {
                NotificationActionUnlock.showUnlockMessage(this@NotificationUnlockActivity)
                finish()
            }
        })
    }

    override fun onDestroy() {
        request?.let(NotificationActionUnlock::finish)
        super.onDestroy()
    }
}
