package ca.saboor.larpdot.ui.overlay

import android.app.Notification
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandColor
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.CustomNotificationArtwork
import ca.saboor.larpdot.service.CustomConditionJoin
import ca.saboor.larpdot.service.CustomNotificationCondition
import ca.saboor.larpdot.service.CustomNotificationField
import ca.saboor.larpdot.service.CustomNotificationOperator
import ca.saboor.larpdot.service.CustomNotificationRule
import ca.saboor.larpdot.service.LockScreenNotificationPolicy
import ca.saboor.larpdot.service.isValidNotificationPattern
import ca.saboor.larpdot.service.isVisibleOnLockScreen
import ca.saboor.larpdot.service.matchesNotificationPattern
import ca.saboor.larpdot.service.matchingCustomNotificationIds
import ca.saboor.larpdot.service.matchingNotification
import ca.saboor.larpdot.service.resolveSources
import ca.saboor.larpdot.ui.components.parseRgbHex
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import ca.saboor.larpdot.ui.components.toRgbHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIslandComponentsTest {
    @Test fun dismissingNotificationCustomIslandOnlyHidesItsCurrentNotification() {
        val island = CustomIsland(
            "first",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = CustomNotificationRule(packageName = "source"),
        )
        val islands = listOf(island, island.copy(id = "second"))
        val notification = CustomNotification("current", "source", "status", "Download", "Ready", 2, emptyList())
        val older = notification.copy(key = "older", postedAt = 1)
        val newer = notification.copy(key = "newer", postedAt = 3)
        val tracker = IslandDismissalTracker()
        fun visibleIds(vararg notifications: CustomNotification) = matchingCustomNotificationIds(
            islands,
            notifications.toList(),
            deviceLocked = false,
            isDismissed = tracker::isCustomNotificationDismissed,
        )

        tracker.dismissCustomNotification(island.id, notification.key)
        assertEquals(setOf("second"), visibleIds(older, notification.copy(text = "Updated")))
        assertEquals(setOf("first", "second"), visibleIds(notification, newer))
        assertEquals(setOf("second"), visibleIds(notification))
        tracker.pruneCustomNotifications(setOf(older.key))
        assertEquals(setOf("first", "second"), visibleIds(notification))
    }

    @Test fun notificationImagesUseTheMatchedSourceAndAreHiddenWhileLocked() {
        val artwork = CustomNotificationArtwork(null, null, null)
        val matching = CustomNotification("1", "source", "status", "Download", "Ready", 1, emptyList(), artwork = artwork)
        val unrelated = matching.copy(key = "2", packageName = "other", postedAt = 2, artwork = null)
        val items = mapOf(matching.key to matching, unrelated.key to unrelated)
        val island = CustomIsland(
            "custom",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = CustomNotificationRule(packageName = "source"),
        )
        val media = MediaTrackInfo(playerPackageName = "player")
        val unlocked = island.resolveSources(media, null, emptyList(), items, locked = false)
        assertEquals(artwork, unlocked.image)
        assertEquals("source", unlocked.appPackage)
        val lockedDefault = island.resolveSources(media, null, emptyList(), items, locked = true)
        assertNull(lockedDefault.image)
        assertNull(lockedDefault.appPackage)

        // When system lock-screen settings allow showing sensitive notification details, show on lockscreen.
        val allowAllPolicy = LockScreenNotificationPolicy(
            showNotifications = true,
            allowPrivateNotifications = true,
            isSecureLockScreen = true,
        )
        val lockedAllowed = island.resolveSources(media, null, emptyList(), items, locked = true, lockScreenPolicy = allowAllPolicy)
        assertEquals(artwork, lockedAllowed.image)
        assertEquals("source", lockedAllowed.appPackage)
        assertEquals(
            setOf("custom"),
            matchingCustomNotificationIds(listOf(island), items.values, deviceLocked = true, lockScreenPolicy = allowAllPolicy),
        )

        // Per-channel or Android 15 OTP private/secret override still hides the notification on lockscreen.
        val redacted = matching.copy(lockscreenVisibilityOverride = Notification.VISIBILITY_PRIVATE)
        assertFalse(redacted.isVisibleOnLockScreen(allowAllPolicy))

        // Public notification is allowed when showNotifications=true even if private details are hidden.
        val hidePrivatePolicy = LockScreenNotificationPolicy(
            showNotifications = true,
            allowPrivateNotifications = false,
            isSecureLockScreen = true,
        )
        assertFalse(matching.isVisibleOnLockScreen(hidePrivatePolicy))
        val publicNotif = matching.copy(visibility = Notification.VISIBILITY_PUBLIC)
        assertTrue(publicNotif.isVisibleOnLockScreen(hidePrivatePolicy))
    }

    @Test fun markdownStylesHeadingsAndKeepsLiveValuesLiteral() {
        val rendered = renderCustomIslandMarkdown(
            "# {song_title}\n\n## Details\n\n- **Bold** and *italic*",
            mapOf("song_title" to "**Live title**"),
        )
        assertEquals("**Live title**\nDetails\n• Bold and italic", rendered.text)
        assertTrue(rendered.spanStyles.any { it.item.fontSize == 28.sp })
        assertTrue(rendered.spanStyles.any { it.item.fontSize == 24.sp })
        assertTrue(rendered.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(rendered.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test fun templatesReplaceKnownPlaceholdersAndPreserveLiteralText() {
        assertEquals("Playing Song by Artist {unknown}", customIslandText(
            "Playing {song_title} by {artist} {unknown}",
            mapOf("song_title" to "Song", "artist" to "Artist"),
        ))
    }

    @Test fun notificationRuleSelectsNewestMatchingAppChannelAndText() {
        val older = CustomNotification("old", "app", "status", "Download", "Ready", 1, emptyList())
        val newer = older.copy(key = "new", postedAt = 4)
        val wrongApp = newer.copy(packageName = "other", postedAt = 5)
        val wrongChannel = newer.copy(channelId = "other", postedAt = 6)
        val wrongText = newer.copy(text = "Waiting", postedAt = 7)
        val island = CustomIsland("custom", notificationRule = CustomNotificationRule("app", "status", "download", "ready"))
        assertEquals(newer, island.matchingNotification(listOf(older, newer, wrongApp, wrongChannel, wrongText)))
        assertNull(island.matchingNotification(listOf(wrongApp, wrongChannel, wrongText)))
    }

    @Test fun notificationPatternsSupportWildcardsRegexAndSafeValidation() {
        // Wildcards (* and ?)
        assertTrue(matchesNotificationPattern("Get off in 5 stops", "Get off in * stops"))
        assertTrue(matchesNotificationPattern("Get off in 12 stops", "get off in * stops"))
        assertTrue(matchesNotificationPattern("Get off in 1 stop", "Get off in * stop*"))
        assertFalse(matchesNotificationPattern("Board bus 920", "Get off in * stops"))

        assertTrue(matchesNotificationPattern("Get off in 5 stops", "Get off in ? stops"))
        assertFalse(matchesNotificationPattern("Get off in 12 stops", "Get off in ? stops"))

        // Escaped wildcards & regex metacharacters treated literally outside /.../
        assertTrue(matchesNotificationPattern("Rating: 5* (great)", "5\\* (great)"))
        assertFalse(matchesNotificationPattern("Rating: 50 (great)", "5\\* (great)"))

        // Regex via /pattern/
        assertTrue(matchesNotificationPattern("Get off in 1 stop", "/Get off in \\d+ stops?/"))
        assertTrue(matchesNotificationPattern("Get off in 14 stops", "/Get off in \\d+ stops?/"))
        assertFalse(matchesNotificationPattern("Get off now", "/Get off in \\d+ stops?/"))

        // Invalid regex never throws and reports invalid
        assertTrue(isValidNotificationPattern("Get off in * stops"))
        assertTrue(isValidNotificationPattern("/Get off in \\d+ stops?/"))
        assertFalse(isValidNotificationPattern("/[unclosed/"))
        assertFalse(matchesNotificationPattern("anything", "/[unclosed/"))

        // Rule matching integration with Transit-like notifications
        val stop5 = CustomNotification("1", "com.thetransitapp.droid", "go", "Get off in 5 stops", "", 1, emptyList())
        val stop2 = stop5.copy(key = "2", title = "Get off in 2 stops", postedAt = 2)
        val unrelated = stop5.copy(key = "3", title = "Which line are you on?", postedAt = 3)
        val rule = CustomNotificationRule("com.thetransitapp.droid", "go", titleContains = "Get off in * stops")
        assertTrue(rule.matches(stop5))
        assertTrue(rule.matches(stop2))
        assertFalse(rule.matches(unrelated))
    }

    @Test fun notificationRuleMatchesAndExtractsCapturesAcrossSelectedApps() {
        val notification = CustomNotification("1", "com.first", "tracking", "Order 23", "", 1, emptyList())
        val rule = CustomNotificationRule(
            packageName = "com.first",
            channelId = "tracking",
            titleContains = "Order (*)",
        ).withSourcePackages(listOf("com.first", "com.second"))
        val second = notification.copy(packageName = "com.second", channelId = "delivery")
        assertTrue(rule.matches(notification))
        assertTrue(rule.matches(second))
        assertEquals("23", rule.extractCaptures(second)["1"])
        assertFalse(rule.matches(notification.copy(channelId = "news")))
        assertFalse(rule.matches(second.copy(title = "News")))
        assertFalse(rule.matches(second.copy(packageName = "com.other")))
        assertTrue(rule.withSourcePackages(listOf("com.second")).matches(second))
        assertFalse(rule.withSourcePackages(emptyList()).matches(second))
    }

    @Test fun notificationConditionListSupportsOrAndMixedPrecedenceAndNegation() {
        val base = CustomNotification("1", "com.app", "nav", "Walk 5 min", "Head north on Main", 1, emptyList())

        // Title contains A OR Title contains B
        val orRule = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Walk", CustomConditionJoin.AND),
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Get off", CustomConditionJoin.OR),
            ),
        )
        assertTrue(orRule.matches(base))
        assertTrue(orRule.matches(base.copy(title = "Get off in 2 stops")))
        assertFalse(orRule.matches(base.copy(title = "Trip complete")))

        // Title contains A AND Title contains B
        val andRule = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Walk", CustomConditionJoin.AND),
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "min", CustomConditionJoin.AND),
            ),
        )
        assertTrue(andRule.matches(base))
        assertFalse(andRule.matches(base.copy(title = "Walk now")))

        // Mixed precedence: (Title contains Walk AND Description does not contain Cancelled) OR Title contains Arriving
        val mixedRule = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Walk", CustomConditionJoin.AND),
                CustomNotificationCondition(CustomNotificationField.TEXT, CustomNotificationOperator.NOT_CONTAINS, "Cancelled", CustomConditionJoin.AND),
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Arriving", CustomConditionJoin.OR),
            ),
        )
        assertTrue(mixedRule.matches(base))
        assertFalse(mixedRule.matches(base.copy(text = "Cancelled trip")))
        assertTrue(mixedRule.matches(base.copy(title = "Arriving now", text = "Cancelled trip")))

        // Blank patterns are ignored rather than failing the rule
        val withBlank = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "", CustomConditionJoin.AND),
                CustomNotificationCondition(CustomNotificationField.TITLE, CustomNotificationOperator.CONTAINS, "Walk", CustomConditionJoin.AND),
            ),
        )
        assertTrue(withBlank.matches(base))
    }

    @Test fun customAnnouncementFollowsTheRightTitleOrTheWinningTitleCapture() {
        val rule = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, pattern = "/Ride (?<value>.*)/"),
                CustomNotificationCondition(CustomNotificationField.TEXT, pattern = "/Next: (?<value>.*)/", join = CustomConditionJoin.OR),
            ),
        )
        val island = CustomIsland("custom", notificationRule = rule)
        val notification = CustomNotification("n", "com.app", "", "Ride Line 2", "Next: King St", 1, emptyList())
        fun resolve(rightText: String, item: CustomNotification = notification): CompactAnnouncementText =
            customIslandAnnouncementText(
                requireNotNull(ca.saboor.larpdot.service.buildCustomNotificationAnnouncement(item)),
                island.copy(right = island.right.copy(text = rightText)),
                item,
            )

        for (rightText in listOf("{title}", "{1}", "{group1}", "Line: {value}")) {
            val announcement = resolve(rightText)
            assertEquals("Next: King St", announcement.leadingText)
            assertEquals("Ride Line 2", announcement.trailingText)
            assertEquals("Next: King St · Ride Line 2", announcement.label)
        }

        assertFalse(resolve("{description}").titleOnRight)
        assertFalse(resolve("{value}", notification.copy(title = "Trip")).titleOnRight)
        val titleOnly = resolve("{title}", notification.copy(text = ""))
        assertEquals("", titleOnly.leadingText)
        assertEquals("Ride Line 2", titleOnly.trailingText)
        assertEquals("Ride Line 2", titleOnly.label)

        // Single-text announcements always place the lone text on the right side even when titleOnRight is false.
        val titleOnlyDefault = resolve("{description}", notification.copy(text = ""))
        assertTrue(titleOnlyDefault.effectiveTitleOnRight)
        assertEquals("", titleOnlyDefault.leadingText)
        assertEquals("Ride Line 2", titleOnlyDefault.trailingText)

        val directTitleOnly = CompactAnnouncementText(title = "Timer finished", subtitle = "")
        assertTrue(directTitleOnly.effectiveTitleOnRight)
        assertEquals("", directTitleOnly.leadingText)
        assertEquals("Timer finished", directTitleOnly.trailingText)

        val directSubtitleOnly = CompactAnnouncementText(title = "", subtitle = "2 min left", titleOnRight = true)
        assertFalse(directSubtitleOnly.effectiveTitleOnRight)
        assertEquals("", directSubtitleOnly.leadingText)
        assertEquals("2 min left", directSubtitleOnly.trailingText)
    }

    @Test fun announcementRevealsAroundTheActualCaptureInEachField() {
        val rule = CustomNotificationRule(
            packageName = "com.app",
            conditions = listOf(
                CustomNotificationCondition(CustomNotificationField.TITLE, pattern = "/Stop (?<stop>Central)/"),
                CustomNotificationCondition(CustomNotificationField.TEXT, pattern = "/in (3) minutes/"),
            ),
        )
        val island = CustomIsland("custom", notificationRule = rule)
        val item = CustomNotification(
            "n", "com.app", "", "  Central • Stop Central now  ", "Leaves in 3 minutes", 1, emptyList(),
        )
        val announcement = customIslandAnnouncementText(
            requireNotNull(ca.saboor.larpdot.service.buildCustomNotificationAnnouncement(item)),
            island.copy(left = island.left.copy(text = "{group2}"), right = island.right.copy(text = "{stop}")),
            item,
        )

        assertTrue(announcement.titleOnRight)
        assertEquals(15..21, announcement.titleRange)
        assertEquals(10..10, announcement.subtitleRange)
        val beginning = androidx.compose.ui.text.buildAnnotatedString {
            appendAnnouncementSide(announcement, leading = false, androidx.compose.ui.graphics.Color.Cyan, reveal = 0f)
        }
        val hidden = beginning.spanStyles.filter { it.item.color == androidx.compose.ui.graphics.Color.Transparent }
        assertEquals(listOf(0 to 15, 22 to 26), hidden.map { it.start to it.end })

        // Single-text notification moved to right wing still finds a left-wing regex capture range.
        val titleOnlyNotif = item.copy(text = "")
        val titleOnlyIsland = island.copy(
            notificationRule = rule.copy(conditions = listOf(rule.conditions.first())),
            left = island.left.copy(text = "{stop}"),
            right = island.right.copy(text = null),
        )
        val singleSide = customIslandAnnouncementText(
            requireNotNull(ca.saboor.larpdot.service.buildCustomNotificationAnnouncement(titleOnlyNotif)),
            titleOnlyIsland,
            titleOnlyNotif,
        )
        assertTrue(singleSide.effectiveTitleOnRight)
        assertEquals(15..21, singleSide.trailingRange)
    }

    @Test fun captureStaysWithinTheSpaceOpenedByTheWing() {
        // At rest the right and left wings hug their respective outside edges.
        assertEquals(12, captureOffset(12, 90, 30, 0f, TextAlign.Start))
        assertEquals(0, captureOffset(12, 90, 30, 0f, TextAlign.End))
        // A prefix three times the suffix length gets three quarters of the available space.
        assertEquals(15, captureOffset(20, 90, 30, 0.5f, TextAlign.Start))
        assertEquals(5, captureOffset(20, 30, 90, 0.5f, TextAlign.End))
        assertEquals(0, captureOffset(-2, 30, 90, 0.5f, TextAlign.Start))
        assertEquals(90, captureOffset(132, 90, 30, 1f, TextAlign.Start))
        assertEquals(102, captureOffset(132, 90, 30, 1f, TextAlign.End))
    }

    @Test fun outwardBlurWaveRadiatesFromRegexEdgeAndSettlesSharp() {
        assertEquals(0f, outwardExpandFraction(0f), 0.0001f)
        assertEquals(1f, outwardExpandFraction(1f), 0.0001f)
        assertTrue(outwardExpandFraction(0.3f) > 0.5f)

        // At reveal = 0, flanking text is completely hidden everywhere.
        val atZeroNear = outwardWaveAlphas(u = 0f, reveal = 0f)
        assertEquals(0f, atZeroNear.sharpAlpha, 0.0001f)
        assertEquals(0f, atZeroNear.blurAlpha, 0.0001f)

        // Early in reveal, text right next to the regex blurs in first while the outer edge is still hidden.
        val earlyNear = outwardWaveAlphas(u = 0f, reveal = 0.14f)
        val earlyFar = outwardWaveAlphas(u = 1f, reveal = 0.14f)
        assertTrue(earlyNear.blurAlpha > 0.2f)
        assertEquals(0f, earlyNear.sharpAlpha, 0.0001f)
        assertEquals(0f, earlyFar.blurAlpha, 0.0001f)

        // Mid reveal, inner edge is sharp, middle is blurring in, far edge is still behind.
        val midInner = outwardWaveAlphas(u = 0f, reveal = 0.45f)
        val midOuter = outwardWaveAlphas(u = 0.5f, reveal = 0.45f)
        assertEquals(1f, midInner.sharpAlpha, 0.0001f)
        assertEquals(0f, midInner.blurAlpha, 0.0001f)
        assertTrue(midOuter.blurAlpha > 0f)

        // At reveal = 1, the entire segment is 100% sharp with zero blur.
        for (u in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val done = outwardWaveAlphas(u = u, reveal = 1f)
            assertEquals(1f, done.sharpAlpha, 0.0001f)
            assertEquals(0f, done.blurAlpha, 0.0001f)
        }

        // Secondary bubble combined label shifts trailing capture range past "leading · ".
        val combined = CompactAnnouncementText(
            title = "Stop Central now",
            subtitle = "Line 2",
            titleOnRight = true,
            titleRange = 5..11,
        )
        assertEquals("Line 2 · Stop Central now", combined.label)
        assertEquals(14..20, combinedAnnouncementRevealRange(combined))
        assertEquals("Central", combined.label.substring(combinedAnnouncementRevealRange(combined)!!))
    }

    @Test fun notificationConditionsCaptureWildcardRegexNamedAndBranchGroupsForPlaceholders() {
        // Wildcard capture group: Get off in (*) stops
        val wildcardRule = CustomNotificationRule(
            packageName = "com.thetransitapp.droid",
            conditions = listOf(
                CustomNotificationCondition(
                    field = CustomNotificationField.TITLE,
                    operator = CustomNotificationOperator.CONTAINS,
                    pattern = "Get off in (*) stops",
                ),
            ),
        )
        val stopNotif = CustomNotification("1", "com.thetransitapp.droid", "go", "Get off in 4 stops", "Next: King St", 1, emptyList())
        assertEquals(listOf("1"), wildcardRule.declaredCapturePlaceholders())
        val wildcardCaptures = wildcardRule.extractCaptures(stopNotif)
        assertEquals("4", wildcardCaptures["1"])
        assertEquals("4", wildcardCaptures["group1"])
        assertEquals("4 stops", customIslandText("{1} stops", wildcardCaptures))

        // Named regex capture group + OR branches resetting group numbering cleanly
        val orCaptureRule = CustomNotificationRule(
            packageName = "com.thetransitapp.droid",
            conditions = listOf(
                CustomNotificationCondition(
                    field = CustomNotificationField.TITLE,
                    operator = CustomNotificationOperator.CONTAINS,
                    pattern = "/Walk (?<eta>\\d+ min)/",
                    join = CustomConditionJoin.AND,
                ),
                CustomNotificationCondition(
                    field = CustomNotificationField.TITLE,
                    operator = CustomNotificationOperator.CONTAINS,
                    pattern = "/Ride (?<eta>\\d+ min) on (\\w+)/",
                    join = CustomConditionJoin.OR,
                ),
            ),
        )
        val walkNotif = stopNotif.copy(title = "Walk 6 min to bus stop")
        val rideNotif = stopNotif.copy(title = "Ride 14 min on Line2")
        assertEquals(listOf("eta", "1", "2"), orCaptureRule.declaredCapturePlaceholders())

        val walkCaptures = orCaptureRule.extractCaptures(walkNotif)
        assertEquals("6 min", walkCaptures["eta"])
        assertEquals("6 min", walkCaptures["1"])

        val rideCaptures = orCaptureRule.extractCaptures(rideNotif)
        assertEquals("14 min", rideCaptures["eta"])
        assertEquals("14 min", rideCaptures["1"])
        assertEquals("Line2", rideCaptures["2"])

        // AND branch accumulates captures across title and description
        val andCaptureRule = CustomNotificationRule(
            packageName = "com.thetransitapp.droid",
            conditions = listOf(
                CustomNotificationCondition(
                    field = CustomNotificationField.TITLE,
                    operator = CustomNotificationOperator.CONTAINS,
                    pattern = "Walk (*) min",
                    join = CustomConditionJoin.AND,
                ),
                CustomNotificationCondition(
                    field = CustomNotificationField.TEXT,
                    operator = CustomNotificationOperator.CONTAINS,
                    pattern = "Next: (?<stop>*)",
                    join = CustomConditionJoin.AND,
                ),
            ),
        )
        val andNotif = stopNotif.copy(title = "Walk 3 min", text = "Next: Union Station")
        val andCaptures = andCaptureRule.extractCaptures(andNotif)
        assertEquals("3", andCaptures["1"])
        assertEquals("Union Station", andCaptures["2"])
        assertEquals("Union Station", andCaptures["stop"])
        assertEquals("3m • Union Station", customIslandText("{1}m • {stop}", andCaptures))

        // customIslandPlaceholders exposes declared capture placeholders for wing/text editors
        val island = CustomIsland(
            id = "transit",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = andCaptureRule,
        )
        assertEquals(listOf("title", "description", "app", "sender", "conversation", "stop", "1", "2"), customIslandPlaceholders(island))
    }

    @Test fun customWingMorphLinksMatchSameIconsAndImagesAcrossSidesAndSecondaryBubbles() {
        val base = CustomIsland(
            id = "morph",
            left = CustomIslandSlot(image = CustomIslandImage.APP_ICON, width = 64, height = 24),
            right = CustomIslandSlot(icon = CustomIslandIcon.NAVIGATION, width = 64, height = 24),
            expandedLeft = CustomIslandSlot(image = CustomIslandImage.APP_ICON, width = 44, height = 44),
            expandedRight = CustomIslandSlot(icon = CustomIslandIcon.NAVIGATION, width = 44, height = 44),
        )
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.LEFT, rightCompactTarget = CustomWingSide.RIGHT),
            resolveCustomWingMorphLinks(base, fromSecondaryBubble = false),
        )
        // Secondary bubble only renders its first non-widget wing (left) and links it to matching expanded wing
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.LEFT, rightCompactTarget = null),
            resolveCustomWingMorphLinks(base, fromSecondaryBubble = true),
        )

        // Cross-side match when compact left matches expanded right
        val swapped = CustomIsland(
            id = "swapped",
            left = CustomIslandSlot(icon = CustomIslandIcon.STAR, width = 64, height = 24),
            expandedRight = CustomIslandSlot(icon = CustomIslandIcon.STAR, width = 44, height = 44),
        )
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.RIGHT, rightCompactTarget = null),
            resolveCustomWingMorphLinks(swapped, fromSecondaryBubble = false),
        )

        // Different icons/images or swipe-down-only islands do not morph
        val mismatched = base.copy(
            expandedLeft = CustomIslandSlot(icon = CustomIslandIcon.TIMER, width = 44, height = 44),
            expandedRight = CustomIslandSlot(image = CustomIslandImage.ALBUM_ART, width = 44, height = 44),
        )
        assertEquals(CustomWingMorphLinks(), resolveCustomWingMorphLinks(mismatched, fromSecondaryBubble = false))
        assertEquals(
            CustomWingMorphLinks(),
            resolveCustomWingMorphLinks(base.copy(visibility = CustomIslandVisibility.SWIPE_DOWN), fromSecondaryBubble = false),
        )

        // Matching wing text also morphs and reports content cleanly
        val textIsland = CustomIsland(
            id = "text-wings",
            left = CustomIslandSlot(text = "{progress}", width = 56, height = 24),
            expandedLeft = CustomIslandSlot(text = "{progress}", width = 64, height = 44),
        )
        assertTrue(textIsland.left.hasContent)
        assertTrue(textIsland.expandedLeft.hasContent)
        assertFalse(CustomIslandSlot(text = "   ", width = 56, height = 24).hasContent)
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.LEFT, rightCompactTarget = null),
            resolveCustomWingMorphLinks(textIsland, fromSecondaryBubble = false),
        )
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.LEFT, rightCompactTarget = null),
            resolveCustomWingMorphLinks(textIsland, fromSecondaryBubble = true),
        )

        // Notification icon wing morphs and supports icon color
        val notifIconIsland = CustomIsland(
            id = "notif-icon-wings",
            left = CustomIslandSlot(image = CustomIslandImage.NOTIFICATION_ICON, width = 64, height = 24),
            expandedLeft = CustomIslandSlot(image = CustomIslandImage.NOTIFICATION_ICON, width = 44, height = 44),
        )
        assertTrue(notifIconIsland.left.supportsIconColor)
        assertTrue(notifIconIsland.expandedLeft.supportsIconColor)
        assertEquals(
            CustomWingMorphLinks(leftCompactTarget = CustomWingSide.LEFT, rightCompactTarget = null),
            resolveCustomWingMorphLinks(notifIconIsland, fromSecondaryBubble = false),
        )
    }

    @Test
    fun colorPickerResolutionAndHexParsingHandleDynamicAndCustomColors() {
        val materialYou = Color(0xFFD0BCFF)
        val dominant = Color(0xFF4CAF50)

        assertEquals(
            materialYou,
            resolveCustomIslandColor(
                CustomIslandColor(CustomColorMode.MATERIAL_YOU, 0x112233),
                materialYou,
                dominant,
            ),
        )
        assertEquals(
            dominant,
            resolveCustomIslandColor(
                CustomIslandColor(CustomColorMode.DOMINANT, 0x112233),
                materialYou,
                dominant,
            ),
        )
        assertEquals(
            materialYou,
            resolveCustomIslandColor(
                CustomIslandColor(CustomColorMode.DOMINANT, 0x112233),
                materialYou,
                null,
            ),
        )
        assertEquals(
            Color(0xFFFF7043),
            resolveCustomIslandColor(
                CustomIslandColor(CustomColorMode.CUSTOM, 0xFF7043),
                materialYou,
                dominant,
            ),
        )

        assertEquals("00FF0A", 0x00FF0A.toRgbHex())
        assertEquals(0xFF7043, "#ff7043".parseRgbHex())
        assertEquals(0x000000, "000000".parseRgbHex())
        assertNull("12345".parseRgbHex())
        assertNull("GGGGGG".parseRgbHex())
    }

    @Test fun actionButtonVisualsSupportDefaultMaterialYouAppColorAndButtonGroup() {
        val materialPrimary = Color(0xFFD0BCFF)
        val appAccent = Color(0xFF1A73E8)

        val defaultFilled = resolveActionButtonVisuals(
            style = ca.saboor.larpdot.service.OverlayPreferences.PlaybackControlsStyle(
                skipBackground = true,
                cornerRadiusDp = 20f,
                material3ButtonGroup = false,
                buttonColorMode = ca.saboor.larpdot.service.OverlayPreferences.ButtonColorMode.DEFAULT,
            ),
            materialYouPrimary = materialPrimary,
            appColor = appAccent,
        )
        assertEquals(Color.White.copy(alpha = 0.14f), defaultFilled.containerColor)
        assertEquals(Color.White, defaultFilled.contentColor)
        assertEquals(8f, defaultFilled.spacing.value, 0.01f)

        val materialYouFilled = resolveActionButtonVisuals(
            style = ca.saboor.larpdot.service.OverlayPreferences.PlaybackControlsStyle(
                skipBackground = true,
                cornerRadiusDp = 16f,
                material3ButtonGroup = true,
                buttonColorMode = ca.saboor.larpdot.service.OverlayPreferences.ButtonColorMode.MATERIAL_YOU,
            ),
            materialYouPrimary = materialPrimary,
            appColor = appAccent,
        )
        assertEquals(materialPrimary, materialYouFilled.containerColor)
        assertEquals(activityButtonContentColor(materialPrimary), materialYouFilled.contentColor)
        assertEquals(3f, materialYouFilled.spacing.value, 0.01f)
        assertTrue(materialYouFilled.isGroup)

        val appColorBorderless = resolveActionButtonVisuals(
            style = ca.saboor.larpdot.service.OverlayPreferences.PlaybackControlsStyle(
                skipBackground = false,
                buttonColorMode = ca.saboor.larpdot.service.OverlayPreferences.ButtonColorMode.APP_COLOR,
            ),
            materialYouPrimary = materialPrimary,
            appColor = appAccent,
        )
        assertEquals(Color.Transparent, appColorBorderless.containerColor)
        assertEquals(appAccent, appColorBorderless.contentColor)

        // Custom island codec round-trips buttonColorMode cleanly
        val island = CustomIsland(
            id = "btn-island",
            components = listOf(
                ca.saboor.larpdot.service.CustomIslandComponent(
                    kind = ca.saboor.larpdot.service.CustomComponentKind.BUTTONS,
                    buttonStyle = ca.saboor.larpdot.service.OverlayPreferences.PlaybackControlsStyle(
                        skipBackground = true,
                        cornerRadiusDp = 14f,
                        material3ButtonGroup = true,
                        buttonColorMode = ca.saboor.larpdot.service.OverlayPreferences.ButtonColorMode.MATERIAL_YOU,
                    ),
                ),
            ),
        )
        val encoded = ca.saboor.larpdot.service.CustomIslandJsonCodec.encodeIsland(
            island = island,
            includeWidgets = false,
            includeIds = true,
        )
        val decoded = ca.saboor.larpdot.service.CustomIslandJsonCodec.decodeIsland(
            json = encoded,
            includeWidgets = false,
            freshIds = false,
        )
        val decodedStyle = decoded.components.single().buttonStyle
        assertEquals(ca.saboor.larpdot.service.OverlayPreferences.ButtonColorMode.MATERIAL_YOU, decodedStyle.buttonColorMode)
        assertEquals(14f, decodedStyle.cornerRadiusDp, 0.01f)
        assertTrue(decodedStyle.material3ButtonGroup)
        assertTrue(decodedStyle.skipBackground)
    }

    @Test fun liveActivityAppCustomNotificationContentLookupAndCustomIslandConditionWork() {
        assertTrue(ca.saboor.larpdot.service.isDecoratedCustomViewTemplate("android.app.Notification\$DecoratedCustomViewStyle"))
        assertTrue(ca.saboor.larpdot.service.isDecoratedCustomViewTemplate("android.app.Notification\$DecoratedMediaCustomViewStyle"))
        assertFalse(ca.saboor.larpdot.service.isDecoratedCustomViewTemplate("android.app.Notification\$BigTextStyle"))
        assertFalse(ca.saboor.larpdot.service.isDecoratedCustomViewTemplate(null))

        val navActivity = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "maps-nav-key",
            packageName = "com.google.android.apps.maps",
            appName = "Maps",
            title = "Turn right on Main St",
            text = "12 min",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 100L,
            contentIntent = null,
            actions = emptyList(),
        )
        val plainNavNotif = CustomNotification(
            key = "maps-nav-key",
            packageName = "com.google.android.apps.maps",
            channelId = "navigation",
            title = "Turn right on Main St",
            text = "12 min",
            postedAt = 100L,
            actions = emptyList(),
            hasCustomContent = false,
        )
        val mapsSiblingCustomNotif = CustomNotification(
            key = "maps-transit-custom",
            packageName = "com.google.android.apps.maps",
            channelId = "transit",
            title = "Line 2",
            text = "Next stop",
            postedAt = 150L,
            actions = emptyList(),
            hasCustomContent = true,
        )
        val otherAppCustomNotif = CustomNotification(
            key = "uber-custom",
            packageName = "com.ubercab",
            channelId = "trip",
            title = "Driver arriving",
            text = "2 min",
            postedAt = 200L,
            actions = emptyList(),
            hasCustomContent = true,
        )

        val notifications = mapOf(
            plainNavNotif.key to plainNavNotif,
            mapsSiblingCustomNotif.key to mapsSiblingCustomNotif,
            otherAppCustomNotif.key to otherAppCustomNotif,
        )
        // Looks up sibling custom-content notification from the same app when the navigation notification itself is plain
        assertEquals(
            mapsSiblingCustomNotif,
            ca.saboor.larpdot.service.findAppCustomNotificationContent(navActivity, notifications, locked = false),
        )
        // Prefers the exact activity notification when it has custom content
        val directCustomNav = plainNavNotif.copy(hasCustomContent = true)
        assertEquals(
            directCustomNav,
            ca.saboor.larpdot.service.findAppCustomNotificationContent(
                navActivity,
                notifications + (directCustomNav.key to directCustomNav),
                locked = false,
            ),
        )
        // Respects lock-screen privacy policy when locked
        assertNull(
            ca.saboor.larpdot.service.findAppCustomNotificationContent(
                navActivity,
                notifications,
                locked = true,
                lockScreenPolicy = ca.saboor.larpdot.service.LockScreenNotificationPolicy(showNotifications = false),
            ),
        )
        // Never looks up app notifications for system activities
        assertNull(
            ca.saboor.larpdot.service.findAppCustomNotificationContent(
                navActivity.copy(key = "system_dnd", packageName = "android"),
                notifications,
                locked = false,
            ),
        )

        // CustomNotificationRule with requireCustomContent=true matches any app when no packages selected,
        // or only selected packages when packages are specified.
        val anyAppCustomRule = CustomNotificationRule(requireCustomContent = true)
        assertFalse(anyAppCustomRule.matches(plainNavNotif))
        assertTrue(anyAppCustomRule.matches(mapsSiblingCustomNotif))
        assertTrue(anyAppCustomRule.matches(otherAppCustomNotif))

        val mapsOnlyCustomRule = CustomNotificationRule(
            packageName = "com.google.android.apps.maps",
            requireCustomContent = true,
        )
        assertFalse(mapsOnlyCustomRule.matches(plainNavNotif))
        assertTrue(mapsOnlyCustomRule.matches(mapsSiblingCustomNotif))
        assertFalse(mapsOnlyCustomRule.matches(otherAppCustomNotif))

        // Live Activity custom island with requireCustomContent=true only activates when the app has custom content
        val navCustomIsland = CustomIsland(
            id = "nav-custom-content",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.LIVE_ACTIVITY,
            activityKind = ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
            notificationRule = CustomNotificationRule(requireCustomContent = true),
        )
        val stackWithoutCustom = builtInIslandSlots(
            music = false,
            flashlight = false,
            activity = navActivity,
            shortTerms = emptyList(),
            eligibleActivities = listOf(navActivity),
            customIslands = listOf(navCustomIsland),
            activeNotifications = notifications - mapsSiblingCustomNotif.key,
        )
        assertFalse(stackWithoutCustom.ordered.any { it.content.customIslandId == navCustomIsland.id })

        val stackWithCustom = builtInIslandSlots(
            music = false,
            flashlight = false,
            activity = navActivity,
            shortTerms = emptyList(),
            eligibleActivities = listOf(navActivity),
            customIslands = listOf(navCustomIsland),
            activeNotifications = notifications - otherAppCustomNotif.key,
        )
        assertTrue(stackWithCustom.ordered.any { it.content.customIslandId == navCustomIsland.id })

        // resolveSources exposes sibling custom notification content for LIVE_ACTIVITY custom islands
        val sources = navCustomIsland.resolveSources(
            media = ca.saboor.larpdot.media.MediaTrackInfo(),
            currentActivity = navActivity,
            activities = listOf(navActivity),
            notifications = notifications,
            locked = false,
        )
        assertEquals(mapsSiblingCustomNotif, sources.activityCustomContentNotification)
        assertTrue(sources.hasCustomNotificationContent)

        // JSON codec round-trips requireCustomContent cleanly
        val encoded = ca.saboor.larpdot.service.CustomIslandJsonCodec.encodeIsland(
            island = navCustomIsland,
            includeWidgets = false,
            includeIds = true,
        )
        val decoded = ca.saboor.larpdot.service.CustomIslandJsonCodec.decodeIsland(
            json = encoded,
            includeWidgets = false,
            freshIds = false,
        )
        assertTrue(decoded.notificationRule.requireCustomContent)
    }
}
