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

Send a new snapshot whenever the content changes. An empty snapshot withdraws everything. The top-level fields below continue to publish a standalone island, a Campfire card and a music attachment. The optional lists extend the same version-one snapshot.

| Bundle field | Effect |
| --- | --- |
| `title`, `detail`, `compact` | Standalone card title (100 characters), expanded description (600), and compact status (32). Omitting the title withdraws the card. |
| `campfireTitle`, `campfireSummary`, `campfireDetail` | Campfire-only row and detail page. Supply a title (100 characters), summary (200) and optional multiline detail (2000). Omit the Campfire title to withdraw this row. An independent standalone title is optional. |
| `open` | Provider-created PendingIntent for the Open button. |
| `actionLabel`, `action` | Button label (40 characters) and provider-created PendingIntent. Prefer immutable explicit intents. |
| `track`, `artist`, `attachment` | A line of up to 400 characters at the user’s selected Lyrics position in expanded music when the track title and optional artist match, ignoring case. Update the line as lyrics change. The attachment can use the same action. |

The host supplies no listening history, audio, or current track metadata. Providers obtain any playback information they use independently. This Messenger contract is specific to LarpDot.

### Independent cards and switches

Use `Bundle.putParcelableArrayList` for `cards` and `options`. Each entry is a Bundle with a stable `id` of 1–64 ASCII letters, digits, underscores, periods or hyphens. The host reads the first 32 entries per list and uses the first occurrence of each valid ID. IDs are local to the service. Each snapshot replaces the previous lists. Omit an entry to withdraw it while keeping the others.

A card uses the standalone and Campfire fields above, including its own open action, button and optional expanded surface. Cards share the provider’s priority setting. A switch uses `label` (up to 80 characters) and `checked` (boolean) and appears beneath the provider’s approval switch on the Islands page.

```kotlin
snapshot.putParcelableArrayList("cards", arrayListOf(
    Bundle().apply { putString("id", "order-12"); putString("title", "Groceries"); putString("compact", "4 min") },
    Bundle().apply { putString("id", "order-27"); putString("title", "Dinner"); putString("compact", "12 min") },
))
snapshot.putParcelableArrayList("options", arrayListOf(Bundle().apply {
    putString("id", "completed")
    putString("label", "Show completed orders")
    putBoolean("checked", showCompleted)
}))
```

For a switch change, the host sends message 8 with `id`, the requested `checked` value and the subscription’s reply messenger. Verify the sender and active subscription, apply the change in your app, then publish a fresh complete snapshot with the accepted value. The provider owns the setting. Locking the phone, revoking approval or disconnecting removes its switches and cards.

### Provider-drawn expanded cards

On Android 11 and later an approved service can set `expandedSurface = true` and `heightDp` (64–320) in its ordinary snapshot. Keep publishing the title, detail and actions as a fallback. Draw the expanded UI in your service process using Android’s `SurfaceControlViewHost`.

| Message | Direction | Contract |
|---|---|---|
| 4 | Host → provider | Start a view for the requested `hostToken` (binder), `displayId`, `widthPx` and `heightPx`. Keyed cards also receive their local `cardId`. Use the reply messenger’s binder as the session ID. |
| 5 | Provider → reply messenger | Return the view host’s `surfacePackage` as parcelable `surface`. Optionally send a small `Bitmap` as `snapshot` after visible changes so it can follow the island animation. Keep each dimension at or below 1536 pixels and the uncompressed bitmap at or below 4 MiB. |
| 7 | Host → provider | A completed tap in local pixel coordinates `x`, `y`. Handle it in the view for this reply messenger. |
| 6 | Host → provider | Release that session’s view host. A resize, collapse or disconnection ends the session. Also release all sessions on unbind or host binder death. |

Check the caller and the active subscription before processing session messages. The host requests a live surface once expansion settles and uses the last snapshot during gesture transitions.


### Starlink companion

Build the optional companion with `./gradlew :starlink-provider:assembleDebug`. Install it, open **Starlink for LarpDot**, and enable dish status. Approve **Starlink dish** in LarpDot’s Island providers. While subscribed, the companion checks the dish at `192.168.100.1:9201` over the active Wi-Fi or Ethernet network every ten seconds. Its Campfire card disappears when the dish stops responding. On Android 17 or later, allow local network access in the companion.

Campfire shows the outage reason first. Otherwise the card highlights a dish alert, a current obstruction or packet loss of at least 5%. Tap the card to see additional alerts and available measurements, including smaller amounts of packet loss, throughput, latency, obstruction percentage and uptime.

For the opt-in integration test, run `python3 starlink-provider/src/test/fixtures/dish.py` on the host. On a disposable rootable emulator, redirect outbound TCP traffic for `192.168.100.1:9201` to the emulator host alias `10.0.2.2:9201`. Enable the companion and Wi-Fi, then run the app instrumentation suite with `-e dishFixture true`. This exercises the actual provider subscription, Campfire detail page, revocation and Wi-Fi transitions.
