# AI Agent Instructions

## Do Not Implement

**CRITICAL RULE FOR ALL AI ASSISTANTS:**
Do **NOT** implement, re-introduce, or propose any of the features listed below (including renamed equivalents or partial variants) unless the user explicitly asks to re-add a specific item and remove it from this list.

1. **Flashlight signal modes & safety auto-off timer**
   - Do not add strobe, SOS / Morse code pulsing patterns, strobe speed controls, signal mode switcher chips, or automatic flashlight shutoff / safety countdown timers.
2. **Volume slider activity (Volume HUD)**
   - Do not add a media volume live activity / pill, volume-change broadcast HUD, or expanded volume slider / mute controls inside the Dynamic Island.
3. **Clipboard & screenshot pocket ("Island Pocket" / "Hold in Island")**
   - Do not add screenshot auto-detection (`MediaStore` observers), photo-library permission requests for screenshots, a "Hold in Island" share-sheet target activity, clipboard pinning/holding in the island, or quick-note pocket cards.
4. **Presets outside the built-in Music looks**
   - Built-in visual presets are allowed only in the Music editor. Do not add a general "Quick Presets" gallery or saved user theme presets, including saved Music presets.
   - Do not save Custom Island presets on the device or list saved presets. Presets can be shared, browsed in the catalog, and imported as Custom Islands.
   - Standard JSON configuration backup (export/import/copy/paste) and Reset to Defaults are separate from presets and may remain.
5. **Sleep timer (Music Sleep Timer)**
   - Do not add a music sleep timer, countdown-to-pause timer, sleep timer chips on the expanded music island, or sleep timer controls in Music settings.
6. **Quick timer & stopwatch**
   - Do not add a built-in quick timer, countdown timer launcher, or stopwatch live activity / card inside LarpDot (system/third-party clock notifications handled generically as Live Activities are separate).
7. **Flashlight compact pill tap-action setting**
   - Do not restore the flashlight-specific “Tap to Toggle” / “Tap to Expand” selector. Secondary bubbles match their main island's single-tap action (expanding if no single-tap action exists), and swiping right shows right-side info.
8. **Song history**
   - Do not add the Music History category, a Recently Played list, or local recording of played tracks for song history.
9. **Material 3 bubble shape**
   - Do not add a Material 3 / grouped flattened-corner bubble shape option (`BubbleStyle.MATERIAL_3`, `groupedIslandShape`, or a bubble shape style selector). Bubbles always use uniform rounded corners.

10. **Secondary bubble announcement priority override**
    - Do not boost or reorder island priority or move a secondary bubble to the camera for an announcement. Secondary bubbles announce in their own side slot.

11. **Artificial app return animation**
    - Do not draw an overlay card, icon, or proxy window shrinking into the island when returning Home. A launcher integration may redirect Android's actual closing window animation.

12. **Camera & microphone privacy dots**
    - Do not add camera or microphone usage privacy indicator dots (`CameraManager.AvailabilityCallback` / `AudioManager.AudioRecordingCallback` status dots) inside the Dynamic Island.

13. **Separate Teardrop mode**
    - Do not restore a separate Teardrop cutout mode. Notch uses upper and lower corner radius controls.

14. **Live Update actions in the swipe-left panel**
    - Do not put notification action buttons in the side panel or reveal them with a left swipe. Swipe down reveals the buttons inside the expanded island. Swipe left reveals the full-height group of island controls (Dismiss, Snooze and Mute channel where available) without a separate panel background.

15. **Expanded island stretch and tap scale**
    - Keep swipe stretch and tap-to-scale feedback on minimized islands and secondary dots only. Expanded islands use their normal swipe actions and transitions.
    - Swipe stretch applies to the compact shell. Keep wing content at its normal proportions and anchor each wing to its corresponding shell edge during horizontal swipes.

16. **Website APK downloads**
    - Do not host APKs on the website or add links that direct visitors to APK downloads. General GitHub source links can stay.

17. **Album art glow**
    - Do not restore the album-cover halo or the Album Art Glow setting in music islands. The Dominant Color Glow background control is separate.

18. **Gesture practice**
    - Do not restore Practice gestures buttons, dialogs, or standalone gesture practice for any island type.

19. **Music and Flashlight editor tabs**
    - Do not restore separate Tap to Edit and Misc tabs in the Music or Flashlight editors. Misc belongs in the element grid.

20. **Floating tab labels outside the buttons**
    - Keep the floating bottom tabs compact. Place each label below its icon inside the same tab button and selection indicator.

21. **Separate Camera Cover preview**
    - Keep the Camera Cover controls in Expanded Appearance. Show their effect in the pinned Expanded preview.

22. **Compact island touch area below the status bar**
    - Keep the starting touch area close to the island. A gesture that starts there can continue outside the area without reserving extra space for new touches.

23. **Islands page header**
    - Open the main Islands list with its actions. The bottom navigation label identifies the page.

24. **Website preview outlines**
    - Omit decorative outlines around island previews and camera dots in both compact and expanded states. Keep keyboard focus indicators on interactive controls.

25. **Hidden Live Activities settings**
    - Open Live Activities on the activity list. Keep each activity’s settings on its labeled row and shared styling in Appearance.

26. **Island providers inside Live Activities settings**
    - Keep per-app provider approvals directly on the main Islands list.

27. **Custom island editor tabs and swipe-down visibility**
    - Keep layout, expanded background, visibility, condition and behavior in the custom island element grid. Campfire has a dedicated entry in Islands. Its swipe gesture and built-in overview start enabled and respect saved choices. The overview appears above configured components and widgets in both the overlay and editor preview.

28. **Campfire header and duplicate status**
    - Keep app search at the top, clear of the camera, with a transparent, borderless field even when focused or previewed. Center the animated fire, drifting ash and stars underneath, directly on the island background. Omit the header clock, date, Campfire title, landscape, terrain, separate sky fill, phone battery tile and active-island list. Use dots for custom island pagination.

29. **Built-in destination tracking**
    - Do not add destination entry, device location tracking, or a location foreground service to calculate trip distance or progress. Navigation Live Activities can display directions from another app’s notifications.

30. **Island outline glaze**
    - Keep glossy edge highlights off minimized islands, secondary bubbles, and expanded islands.

31. **Horizontal swipe blur**
    - Keep island content sharp during left and right swipes, including on secondary bubbles.

32. **Expanded island outline**
    - Fade the minimized outline with the expansion gesture or animation. Fully expanded islands and their companion cards have no decorative outline in any outline mode.

33. **Whole-island pulse during a hold**
    - Keep beat-driven scaling out of tap-and-hold feedback on both the main island and secondary music bubble. Preserve the current size at touch-down and hand off smoothly to expansion.

34. **Island-dependent breadcrumbs**
    - Keep the status-bar breadcrumb at its own configured position, respecting the physical display cutout. Islands, bubbles and announcements must not move, resize, hide or intercept taps on it. Overlay windows must never count as app switches.

35. **Close button on the expanded island list**
    - Keep the lock screen and always-on display lists and their previews free of a manual close or hide button.

36. **Lock screen cards over device unlock controls**
    - Keep the expanded list off the system PIN, pattern and password prompt. Restore it when returning to the lock screen.

37. **Notification Hub**
    - Do not aggregate active notifications into a grouped inbox island or a strip of app icons. Individual Live Activities and notification-linked custom islands remain available.

38. **Verification Codes**
    - Do not scan notifications for verification codes, show a dedicated code island, or offer a copy-code action.

39. **Action buttons on the always-on display**
    - Keep AOD islands and their previews read-only and free of action buttons and dismiss panels. Keep controls and swipe-to-dismiss available on the lock screen.

40. **Manual visualizer mode picker**
    - Try Phone Audio and Shizuku first, followed by Preview, BPM and simulated bars. Preview and BPM have independent fallback switches.

41. **Islands over the notification shade**
    - Hide islands and their touch targets while the notification shade or Quick Settings is open, including on the lock screen. Restore them when the panel closes.

42. **Horizontal scaling in the Yaris Easter egg**
    - The “Why’s This Dealer?” bounce changes only the music island’s height. Keep its width fixed on each beat, including in previews and secondary bubbles.

43. **Legacy secondary bubble motion and its toggle**
    - Keep liquid motion as the only secondary bubble animation. Grow bubbles from the neighboring shell and merge them back on dismissal. Keep the icon outside the main island. Do not restore the old slide animation or a switch to disable liquid motion.

44. **Translucent islands when requested blur is missing**
    - With Lite or Full selected, keep each island opaque unless it has its own active blur. This includes Battery Saver, unavailable blur and cards crossing the fingerprint opening. With blur off, respect the saved opacity in either power mode.

45. **Square notification icon slots and equal-width secondary details**
    - Size notification icons from their visible aspect ratio and let each side of a revealed secondary bubble use its measured width. Match side padding to the top and bottom padding. Keep the closed bubble round.

46. **Crowded compact icons and inconsistent music padding**
    - Give boxy icons and wordmarks clearance from the curved shell in main and secondary islands. Keep circular album artwork at its own size and use the same outer spacing for music details in either position.

47. **Campfire fade-in or independent content zoom**
    - Grow Campfire from the live island or camera dot, retaining the live foreground and outline color through the handoff. Size search, fire, widgets and page dots together from the island's current width, including during reversal and spring settling. Do not fade in the panel or its contents during opening. Keep the search text just below the camera and blur the artwork away while a query is present.

48. **Session switcher cards for custom island pages**
    - Keep custom island pagination on horizontal swipes and page dots. Do not add music-style side cards or their slide-and-fade transition to custom islands or the editor preview.

49. **Artificial app launch animation**
    - Leave app opening to Android. Native launch bounds are fine. Do not draw a substitute expansion, fade or blur from the island when an app opens.

50. **Volume popup layering and unlocked island overrides**
    - Hide islands and their touch targets while the system volume panel is open on the lock screen. Restore them when it closes. Use actual window visibility and never a fixed delay after a volume change. Leave unlocked islands and outside taps alone. Do not create underlay windows or cutouts for volume controls.

51. **Hiding secondary bubbles to make room**
    - Keep active secondary bubbles visible when status icons or announcements crowd them. Dynamic sizing also shrinks them when more than three activities are active. Keep closed bubbles round even when the available gap is smaller than a bubble.

52. **Status bar icon avoidance during announcements**
    - Let temporary main and secondary announcements cover status bar icons. Keep an announcing bubble on its own side and resume icon avoidance when the announcement ends.

53. **Fading between lock screen and AOD lists**
    - Morph the same scrolling list and its cards between the two layouts. Move buttons, spacing and backgrounds with the cards. Keep AOD read-only and preserve positions when reversing direction or resizing the window.

54. **Dismiss menu taking over horizontal card gestures**
    - Give expanded list cards their normal horizontal gestures first, including music track changes and custom pages. Only open the dismiss menu on an otherwise unused swipe.

55. **Separate Shizuku switch for duplicate Live Updates**
    - With Shizuku access, automatically hide duplicate status bar Live Updates for eligible islands. Keep silencing notification channels and waking the screen during proximity blackouts optional.

56. **Satellite internet companion**
    - Do not restore the companion app that polls a satellite terminal for connection statistics or its dedicated Campfire card.

### Maintaining this list
When the user rejects or asks to remove a feature so future AI sessions do not rebuild it, add it to the **Do Not Implement** list above with a concise description of what is disallowed.
