# Publish a LarpDot island

LarpDot discovers exported Android services that advertise the following action. The user enables each service individually in **Islands → Island providers**. Approval is tied to the service, installation and signing certificate. The host binds while LarpDot and Live Activities are enabled and the device is unlocked.

```xml
<service android:name=".IslandService" android:exported="true">
    <intent-filter>
        <action android:name="ca.saboor.larpdot.action.ISLAND_PROVIDER" />
    </intent-filter>
</service>
```

Return an Android Messenger binder from the service. The host sends message 1 with protocol version 1 in `arg1` and its Messenger in `replyTo`. It sends message 2 to unsubscribe. Verify the subscriber's UID before sharing data. For private content, also verify the expected host signature or require explicit approval in your app.

```kotlin
private val endpoint = Messenger(object : Handler(Looper.getMainLooper()) {
    override fun handleMessage(msg: Message) {
        if (packageManager.getPackagesForUid(msg.sendingUid)?.contains("ca.saboor.larpdot") != true) return
        when (msg.what) {
            1 -> if (msg.arg1 == 1) {
                host = msg.replyTo
                publish()
            }
            2 -> if (host?.binder == msg.replyTo?.binder) host = null
        }
    }
})
private var host: Messenger? = null
override fun onBind(intent: Intent): IBinder = endpoint.binder
override fun onUnbind(intent: Intent): Boolean {
    host = null
    return false
}
private fun publish() {
    val snapshot = Message.obtain(null, 3).apply {
        data = Bundle().apply {
            putString("title", "Transferring files")
            putString("detail", "3 of 8 files sent")
            putString("compact", "3/8")
        }
    }
    try { host?.send(snapshot) } catch (_: RemoteException) { host = null }
}
```

Send a new snapshot whenever the content changes. An empty snapshot withdraws everything. Each service can publish one standalone island and one music attachment at a time.

| Bundle field | Effect |
| --- | --- |
| `title`, `detail`, `compact` | Standalone card title (100 characters), expanded description (600), and compact status (32). Omitting the title withdraws the card. |
| `open` | Provider-created PendingIntent for the Open button. |
| `actionLabel`, `action` | Button label (40 characters) and provider-created PendingIntent. Prefer immutable explicit intents. |
| `track`, `artist`, `attachment` | A line of up to 400 characters at the user’s selected Lyrics position in expanded music when the track title and optional artist match, ignoring case. Update the line as lyrics change. The attachment can use the same action. |

The host supplies no listening history, audio, or current track metadata. Providers obtain any playback information they use independently. This Messenger contract is specific to LarpDot.

### Provider-drawn expanded cards

On Android 11 and later an approved service can set `expandedSurface = true` and `heightDp` (64–320) in its ordinary snapshot. Keep publishing the title, detail and actions as a fallback. Draw the expanded UI in your service process using Android’s `SurfaceControlViewHost`.

| Message | Direction | Contract |
|---|---|---|
| 4 | Host → provider | Start a view for the requested `hostToken` (binder), `displayId`, `widthPx` and `heightPx`. Use the reply messenger’s binder as the session ID. |
| 5 | Provider → reply messenger | Return the view host’s `surfacePackage` as parcelable `surface`. Optionally send a small `Bitmap` as `snapshot` after visible changes so it can follow the island animation. Keep each dimension at or below 1536 pixels and the uncompressed bitmap at or below 4 MiB. |
| 7 | Host → provider | A completed tap in local pixel coordinates `x`, `y`. Handle it in the view for this reply messenger. |
| 6 | Host → provider | Release that session’s view host. A resize, collapse or disconnection ends the session. Also release all sessions on unbind or host binder death. |

Check the caller and the active subscription before processing session messages. The host requests a live surface once expansion settles and uses the last snapshot during gesture transitions.
