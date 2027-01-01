# Native design refresh — 2026-10-16

Reviewed the 17 HTML files in /home/mhmmd/Downloads by reading their layout/content
and styles. Material You Light 605757 and its duplicate, Material You Dark 5ce317,
One UI 4b4837 and Minimal Monochrome dc9170 provided the main visual ideas.
No reference HTML was executed, copied into the app, modified or uploaded.

## Applied ideas

- Material You: rounded search, tonal hero/cards, selected navigation indicators,
  coordinated light/dark color roles and clear primary/secondary text hierarchy.
- One UI: spacious title, 20–24 dp content padding, rounded grouped surfaces and
  bottom destinations within thumb reach.
- Minimal Monochrome: restrained decoration and readable titles/metadata. The app
  retains a single teal/sage identity; these are inspirations, not 17 selectable skins.

DesignSystem.kt centralizes palette, typography and shapes. Glyphs.kt draws the small
native Canvas icons; its enum does not compile while an icon has no drawing. AppScreen uses a four-destination bottom bar for events, services, map and
registrations; categories/My items remain reachable through secondary chips, with
settings in the header. Search remains visible; advanced filters expand on request.
Details use a tonal title card. Settings has account, appearance and privacy
sections. Existing forms/galleries inherit shared tokens. Arabic strings, start/end
layout, phone digit preferences and original feature/permission APIs are preserved.
System sans-serif fallback renders Arabic; no font or dependency was downloaded.

## Polish pass (component layer)

Components.kt (shared `main` source set) adds reusable pieces: `Tone`, `StatusPill`,
`InlineBanner`, `EmptyState`, `InfoLine`/`InfoRow`, `QuickAction`, `ProgressButton`,
`GroupCard` + `ActionRow` + `RowDivider`, `ToggleRow` (whole-row switch),
`ChoiceChips`/`MultiChoiceChips`, `Avatar`, `StatTile` and a shimmer `SkeletonCard`.
DesignSystem.kt gained tertiary/warning colors, theme shapes, tighter Arabic-friendly
line heights, about 25 more glyphs, RTL mirroring for directional glyphs (back,
forward, backward, logout) and status/navigation bar icon contrast that follows the
app's own light/dark choice. `CatalogCard` accepts an optional `onClick`;
`CatalogDetailTitle` accepts an optional `extra` slot; `CatalogSearch` has a search
icon and clear button. Signatures stay source-compatible with the Telegram editions.

Backend edition behavior changes worth testing:
- Header applies `statusBarsPadding()`; MainActivity calls `enableEdgeToEdge()`;
  content uses `consumeWindowInsets` + `imePadding()`.
- `UiState.depth` drives the header back arrow and `BackHandler`, so Back now exits
  from a top-level destination. Bottom bar/chips call `openTop()`, which drops history.
  The bottom bar and chips show only on top-level list/map screens.
- Errors and the offline notice are dismissible/retryable banners; transient
  messages use a Snackbar; lists show skeletons, then context-aware empty states.
- Registration cards show Reconfirm only for `pending_reconfirm` and Cancel only while
  not cancelled. Category cards toggle Follow/Unfollow from `me/follows/`; the
  organizer card on detail does the same.
- Detail screens group quick actions, information, links/files, photos, schedule and
  report/duplicate. Settings is grouped rows with chip pickers and a switch for Hijri.
- Forms keep the Save button and error banner pinned below the scrolling fields;
  choices of three or fewer use chips, categories use multi-select chips, booleans use
  switches, and date/time fields embed the picker icon.
- The map pans by dragging, caches tiles per zoom (debounced), shows zoom buttons and
  the OSM attribution over the canvas, and keeps coordinate entry and directional pan
  buttons under a collapsible "Coordinates and navigation" section for accessibility.
- New bilingual keys: optional, close, clear_search, get_started, no_results_hint,
  empty_registrations, empty_mine, signin_to_view, guest_title, guest_hint,
  show_password, hide_password, terms_title, privacy_title, *_section titles,
  related_events, map_tools, selected_place.

## Telegram pilot UI

The Telegram pilot shares native date and time pickers, cards, field and search
controls, status components, and design tokens with the backend edition. The
Telegram navigation, catalog, listing editor, rota, and access flows are split
by workflow. Arabic Telegram screens use bundled Noto Sans Arabic, with Western
digits and left-to-right technical input. The default palette remains teal and
sage. Settings offers Android dynamic colour, additional Hijri dates, and theme
controls. Verify typography, contrast, TalkBack and RTL on real devices.

## Verification limits

At the time of that refresh, XML, 313 matching bilingual resource keys, literal references, manifest and
whitespace checks passed. There was no Gradle/build, compilation, native test,
emulator, screenshot or visual rendering. The user must rebuild and check light/
dark, Arabic/English, large text, narrow screens, navigation, keyboard/insets and
expanded-filter pagination. The source refresh does not prove visual acceptance.

## Android UI review decisions

The refresh shares Compose presentation across Telegram Live, the offline demo,
and the backend edition. The final scope keeps backend network requests,
navigation routes, validations, and business workflows on their existing paths.
The Telegram workflow changes below apply to the offline demo where the same
capability is available.

| Review items | Decision |
| --- | --- |
| #1–3, #11, #25, #33, #52, #58, P9–P10 | Shared 16 dp phone gutters, 12 dp list spacing, 640 dp content width, compact headers, a 1 dp listing-card shadow, padded card bodies, Arabic font, semantic colors, and state-aware and purpose-specific icons. |
| #4–6, #16–19, #32, #42–43, #46, P1/P4, N3/N4/N8, E5/E7 | Left-to-right rota axis in both languages and a Saturday-to-Friday Damascus week. Shared themed pickers, localized dates with Western digits, secondary Hijri dates, direction-isolated values, examples as placeholders, and requirements below fields. Use compact weekly hours and share the time-range controls. Retain the backend’s overnight ranges and existing payload. |
| #8–10, #12–15, #29 (Telegram), #44 (Telegram), P2–P3, P5–P7, P11, N5, E1/E3/E4/E8 | Keep catalog state by tab, add local You and a filter sheet, group listing actions, and add offline place suggestions. Use one indicator per operation, explain blocked drafting, restore multiline entry, and move the pin independently of the visible map. Use labeled draft comparisons and short detail transitions. Keep pull-to-refresh as the ordinary manual refresh and retain contextual retry and verification actions. |
| #20–24, #34–36, #45 (visibility), #60, P8, N1/N2/N6/N9, E6/E9 | Use Super admin, map pin, and pinned catalog message. Keep the existing setup flow with a bilingual checklist and expandable help. Place one backup reminder in the catalog and show the invite warning before export. Share dialogs, settings sections, form labels, and visual controls. Dim tiles in dark mode and keep credits visible in About, maps, and relevant pickers. |
| #28, #47, #61, P12 | Use one card-level detail action with a chevron for listings and occurrences. Keep the existing non-adaptive icon shared by the demo and other flavors with their distinct labels. Keep the system-themed splash and match the window background to the app theme before the first Compose frame. |

### Deferred choices

| Review items | Decision and context |
| --- | --- |
| #7 | Verify the suspected keyboard gap on the workflow emulators before changing insets. Check the listing editor and Settings with the keyboard open. Test three-button navigation on API 24 and both navigation modes on API 35 where available. |
| #4, #10, N5, E2 | Defer the spoken rota summary, Telegram drag and zoom, and a catalog-wide Telegram Map destination. Keep the existing panning buttons, listing maps, and Has map filter. |
| #26, #27, #29 (backend), #30/#45 (autofill), #44 (backend) | Earlier choices were debounced search with explicit advanced filters, in-place Load more, a You tab, system autofill, and a searchable city/service sheet. The final backend scope defers those workflow changes. |
| #31, #37–41, #49, N7 | Explicitly deferred the gallery redesign, form draft restoration and discard warning, separate upload feedback, photo resizing, field-level validation, form restructuring, and organizer photo avatar. |
| #48, #50–51, #53 | Earlier choices were contact rows that open the relevant app, currency codes beside prices, registration confirmation followed by an explicit Enable updates action, and a compact searchable roster. These workflow changes and the list API display names are deferred. |
| #54–57, #59, #62, E10 | Defer backend map gestures, tile reuse across visits, marker previews and progressive loading, reactive backend theme switching, optimistic Follow, and migrating all runtime label lookups. Backend map drags can compete with scrolling; Telegram uses taps and directional buttons. The earlier tile-caching choice is retained here for the next map pass. |

### UI acceptance

Workflow **03 Android on emulators** exercises the demo, Live preview fixtures,
and backend validation UI on API 24 and 35. Cases cover independent tab state,
filter reset, saved listings, draft discard, rejected editor inputs, picker and
confirmation cancellation, password visibility, backend credits and navigation,
and card and form actions. The suites also cover Saturday–Friday week
boundaries, open/ongoing status edges, and pin projection across the antimeridian.
Compare Arabic and English in light and dark themes on a narrow phone and a
wide viewport. Include large text, TalkBack, picker cancellation, overnight
backend hours, and accurate Telegram pin placement while map images reload.
Capture the catalog, details, editor, Settings, and dialogs against the source
commit and APK. Workflow 03 passed on API 24 and 35 for commit `eb006e3`, on
21 December 2026 (run 50820213578). The changes below came later and have not been
compiled. Visual acceptance on real phones remains open.

## UI review of 21 December 2026

The review covered both apps, the dashboard, notifications, emails and exports.
Shared pieces that came out of it live in the `main` source set:

| Piece | Use |
| --- | --- |
| `catalogEventTime`, `EventHeader` | Event dates in words, in the event's own zone. Arabic ranges say "من … إلى …", because a dash is reordered in right-to-left text. Date and place come first on cards and details. |
| `zoneRules` | Syria's fixed UTC+03 for old Android versions. Use it instead of `ZoneId.of` for event times. |
| `LoadState`, `LoadFailure` | Loading, an error with Retry, or content. A failed load never looks like an empty list. |
| `NoticeStack`, `BusyBar`, `BottomActionBar` | One notice at a time, progress that moves nothing, and a main action that stays in reach. |
| `PickerField`, `SearchSheet`, `ZonePicker`, `ReminderPicker` | Every picker looks like a text field. Long lists can be searched, and reminder times that have passed are left out. |
| `WeeklyHoursTable`, `WeeklyHoursEditor` | Saturday to Friday in both apps, with copying to other days. |
| `ActionRow(reason = …)`, `DisabledReason` | Says why something is unavailable instead of hiding it or ignoring taps. |

These decisions replace some deferrals above: city, venue and time-zone choices use a
searchable sheet; Load more adds to the same list; an open backend form survives
rotation. A form still closes without a discard warning when Back is used, so the
settings button is hidden while one is open. The other deferrals stand.

The backend app opens the event a notification is about, keeps the list position and
filters on Back, asks guests to sign in where an account is needed, and explains
unverified email before registration fails. The launch animation plays once.
The rota gives each admin a colour that differs from its neighbour in brightness as
well as hue, so it also works for colour-blind readers.

# Design-system consolidation — 2027-01-01

## Palette and tones

`DesignSystem.kt` holds the palette as three pure functions — `catalogLightColors()`,
`catalogDarkColors()` and `catalogBlackColors(base)` — instead of inline literals inside
`MunassiqTheme`. The splash (`CatalogThemeMode.background()`) and any test read the same
functions, so the app and its first frame cannot disagree.

Colors that Material has no role for travel through `LocalCatalogTones` (class `CatalogTones`),
provided by `MunassiqTheme`. Success and Warning keep fixed pairs on purpose: they must keep
meaning "go" and "careful" even when a dynamic wallpaper palette replaces the accent roles.
Components ask for a tone with `toneContainer(tone)` / `toneContent(tone)` and never hardcode
a dark-mode hex check. `LocalCatalogDark` stays only where darkness itself is the fact needed
(the map tile tint).

## Shapes

`Shapes` roles carry the recurring radiants: extraLarge 28, large 24, medium 20, small/extraSmall
12. Two tokens exist for the in-between values: `CatalogBannerShape` (18, banners) and
`CatalogPillShape` (50, pills and badges). Genuinely one-off radiants (14, 16, 22 and the
skeleton's inner boxes) stay as literals until a second use appears.

## Screen switches (backend edition)

AppScreen switches pages inside `AnimatedContent` keyed by the screen entry, mirroring the
Telegram edition: a push slides the new page in from the reading direction, a pop slides the old
page away on top, 190 ms, and everything touching the map skips animation. The view model keeps
the last few left-behind states (`render(entry)`), so the outgoing frame draws the page that left.
Tab/root switches and same-depth replacements do not animate.

## State conventions

- The screen trail (current + history paths) and the open form's typed values survive process
  death through the view model's `SavedStateHandle`. Nothing else about a screen persists; data
  refetches. Form fields that the form spec prefills keep the prefill over the draft.
- Back history is capped at 15. Unreachable entries' saveable slots are released through
  `evictedEntries`; screens kept alive for a possible browse-switch return are not evicted.
- Theme choice applies immediately from state; language change still recreates the activity
  because the locale lives in the activity's base context.
