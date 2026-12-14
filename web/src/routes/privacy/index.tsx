import { component$ } from '@qwik.dev/core';
import type { DocumentHead } from '@qwik.dev/router';
import { GITHUB_REPO_URL } from '~/components/Nav';

export default component$(() => {
  return (
    <article class="mx-auto max-w-3xl px-4 pt-12 sm:px-6 sm:pt-16">
      <header class="mb-10">
        <h1 class="text-4xl font-extrabold tracking-tight sm:text-5xl">
          LarpDot Privacy Policy
        </h1>
        <p class="text-lum-text-secondary mt-3 text-sm">
          Last updated <time dateTime="2026-12-13">December 13, 2026</time>
        </p>
        <p class="text-lum-text-secondary mt-5 text-lg leading-relaxed">
          This policy covers the LarpDot Android app, website, and community
          catalog maintained by Saboor (saboooor).
        </p>
      </header>

      <div class="text-lum-text-secondary [&_h2]:text-lum-text space-y-8 leading-relaxed [&_h2]:mb-3 [&_h2]:text-xl [&_h2]:font-bold [&_p+p]:mt-3">
        <section>
          <h2>Data used on your device</h2>
          <p>
            <strong>Notifications and media.</strong> With Notification Access,
            LarpDot reads notification text, icons, images, progress and
            actions, along with playback status, track details and album art. It
            uses this information to show music, notifications, live activities
            and custom islands. When you use a notification action or playback
            control, LarpDot sends the command to the originating app through
            Android. If you enable verification-code cards, LarpDot looks for codes
            locally in allowed notifications while unlocked. Tapping Copy
            places the selected code on the Android clipboard as sensitive text.
            Notification content stays on your device.
          </p>
          <p>
            <strong>Accessibility and Usage Access.</strong> If enabled, the
            Accessibility service uses app and window information to position
            the overlay, detect the notification shade and fullscreen apps, and
            provide a shortcut to a previous app. It can sample temporary
            screenshots to adjust outline contrast or pick a screen color. The
            screenshots stay on the device and are discarded after sampling.
            Configured gestures can operate the shade or pass taps through the
            overlay. Optional Usage Access can also identify the foreground app.
          </p>
          <p>
            <strong>Optional island cards.</strong> Calendar access lets LarpDot
            read event titles, times, locations, descriptions and calendar names
            and colors from calendars you select.
            The next-alarm and weak-signal cards read Android’s alarm time and
            network signal level. Hotspot usage reads tethering totals with
            Usage Access and a device count when Shizuku supplies it. These
            cards use the information on your device. Apps you approve as island
            providers can send cards, actions and lyrics for matching songs. When
            you open a provider-drawn card, the provider receives its display
            dimensions and taps inside that card. Campfire searches launchable
            apps in the personal and work profiles Android makes available.
            Optional Wi-Fi announcements show the connection name when Android
            supplies it. Destination tracking uses location while a trip is
            active to calculate straight-line distance on your phone. Pausing
            stops location updates and stopping clears the trip. The optional
            Starlink companion reads status from your dish on the local
            network and shares it with LarpDot when you enable it.
          </p>
          <p>
            <strong>Other optional features.</strong> The device-audio
            visualizer uses Android’s audio capture permission to analyze
            playback in memory and draw the waveform. Camera permission enables
            flashlight controls. Nearby Devices access supplies Bluetooth
            connection and battery information. Shizuku can provide additional
            system information and change notification behavior when configured.
            LarpDot uses app and widget information to show available shortcuts
            and widgets, and uses media you choose through Android’s file picker
            to personalize your islands.
          </p>
        </section>

        <section>
          <h2>Data sent when you use online features</h2>
          <p>
            <strong>Music lookup.</strong> Online tempo and audio-preview lookup
            can send search terms such as song title and artist to ReccoBeats,
            Deezer or Apple over HTTPS. LarpDot uses the results to get tempo
            information or download a short audio preview for on-device
            analysis. If you enable synced lyrics, expanding the music player
            can send the song title, artist, album and duration to LRCLIB to
            find timed lyrics. Each provider handles the requests under its own
            privacy policy.
          </p>
          <p>
            <strong>Website and catalog.</strong> Catalog requests include your
            search and filter choices. Copying a catalog entry can send its
            identifier to update a public copy count. Cloudflare hosts the
            website and catalog and processes connection information such as IP
            addresses and request details. Some pages load fonts from Google
            Fonts, which receives the browser’s font requests.
          </p>
          <p>
            <strong>Public submissions.</strong> If you open the submission form
            from the app, your share code can appear in the page URL to prefill
            the form. Publishing makes the configuration, name, description
            and your GitHub username public. Anyone can view or copy the published
            configuration. Review it for private information before submitting.
          </p>
          <p>
            <strong>Catalog sign-in.</strong> The catalog uses your public GitHub
            account ID to identify the owner of each submission. It stores your
            username and a session record, and sets a sign-in cookie that expires
            after 30 days. Signing out ends that browser session.
          </p>
        </section>

        <section>
          <h2>Storage, retention and deletion</h2>
          <p>
            LarpDot keeps settings, saved configurations, selected media and
            cached music analysis in Android’s app storage. Clear storage in
            Android’s app settings to remove those local copies. Android may
            back up eligible data if device backup is enabled. Manage those
            backups through Android and delete any files you exported from the
            location where you saved them. You can revoke access to optional
            features in Android settings.
          </p>
          <p>
            Catalog submissions are stored until removed. To request removal,
            send the catalog entry link through the contact below. Removing an
            entry takes it out of the catalog. Copies other people already made
            remain with them. Website and catalog requests use HTTPS.
          </p>
        </section>

        <section>
          <h2>Privacy contact</h2>
          <p>
            Contact the LarpDot maintainer through the{' '}
            <a
              href={`${GITHUB_REPO_URL}/issues`}
              class="text-lum-text underline underline-offset-4"
            >
              LarpDot issue tracker
            </a>
            . The tracker is public. Keep notification contents, media files,
            backups and other private details out of your report.
          </p>
        </section>
      </div>
    </article>
  );
});

export const head: DocumentHead = {
  title: 'LarpDot Privacy Policy',
  meta: [
    {
      name: 'description',
      content:
        'Learn how the LarpDot Android app, website, and community catalog use your data and how to manage it.',
    },
  ],
};
