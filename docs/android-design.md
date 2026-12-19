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

DesignSystem.kt centralizes palette, typography, shapes and small native Canvas
icons. AppScreen uses a four-destination bottom bar for events, services, map and
registrations; categories/My items remain reachable through secondary chips, with
settings in the header. Browse intros contain descriptive text, not fabricated
user metrics. Search remains visible; advanced filters expand on request.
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
controls. Verify typography, contrast, TalkBack, RTL and startup in the API 24
and 35 acceptance run.

## Verification limits

XML, 313 matching bilingual resource keys, literal references, manifest and
whitespace checks passed. There was no Gradle/build, compilation, native test,
emulator, screenshot or visual rendering. The user must rebuild and check light/
dark, Arabic/English, large text, narrow screens, navigation, keyboard/insets and
expanded-filter pagination. The source refresh does not prove visual acceptance.
