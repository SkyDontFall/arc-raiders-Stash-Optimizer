# Stash Optimizer design system

The app looks like a 70s/80s sci-fi field terminal: warm charcoal panels, cream "paper" ink,
chamfered plates, condensed stencil-style type and a four-colour signal stripe. It's built on
**Jetpack Compose Material 3 Expressive** (material3 1.5, spring-based `MotionScheme.expressive()`,
shape-morphing loading indicators) plus **Haze** for frosted-glass bars.

| Plan | Stash | Settings | Components |
| --- | --- | --- | --- |
| ![](plan.png) | ![](stash.png) | ![](settings.png) | ![](components.png) |

Light theme: ![](plan_light.png) · Launcher icon: ![](icon.png)

## Where things live

- `ui/theme/`: `StashTheme`, palette (`Palette`, `StashColors`), type (`Condensed`, `Body`, `Mono`,
  `StashType`), shapes (`StashShapes`) and motion (`StashMotion`, `LocalReducedMotion`).
  Read extras through `Stash.colors`, `Stash.type` and `Stash.reducedMotion`.
- `ui/components/`: every reusable piece. Each file's KDoc says what it does.
- `ui/gallery/DesignGallery.kt`: a live sample of the Plan, Stash and Settings screens built only from
  components. Copy its patterns when building screens.
- `res/font/`: Barlow, Barlow Condensed and JetBrains Mono (SIL Open Font License), bundled so the app
  works offline.

## Rules

1. **Colour by meaning.** Kind colours (`Stash.colors.kind(category)`) match the web prototype:
   materials teal, ammo/consumables red, gear blue, trinkets yellow, other grey. Green means
   freed/positive, amber means warning, red means over/error. Orange (`primary`) is for actions.
2. **Type.** Titles, labels and numbers use condensed caps (`headline*`, `label*`, `Stash.type.hero`,
   `stat`, `number`; all tabular figures). Body text uses Barlow. Keys, ids, timestamps and eyebrows
   use mono.
3. **Shapes.** Plates are chamfered on the top-start and bottom-end corners (`StashShapes`).
   Don't mix in rounded cards.
4. **Screens.** Root on `Modifier.hudBackground()`. Use a `StashTopBar(scrolled = list.canScrollBackward)`,
   a `LazyColumn` with `contentPadding` so content scrolls under the glass `StashNavBar`, and
   `SectionHeader(index = n)` for numbered sections.
5. **Motion.** Springs for movement (`StashMotion.bouncy/snappy/gentle`), short tweens for colour.
   Signature moves:
   - rolling digits (`AnimatedCounter`)
   - the slot grid powering on in a diagonal wave, with a periodic scan line
   - freed slots pulsing
   - the nav plate sliding between tabs
   - cards expanding
   - list rows cascading in (`Modifier.enterStagger(i)`)
   - fade-through tab transitions (`StashTransitions`)
   - the `ConfirmStamp` slam

   Everything respects the system "Remove animations" setting (`LocalReducedMotion`): loops stop
   and transitions snap.
6. **Touch and accessibility.** All targets are at least 48dp. Steppers repeat on hold, with
   haptic ticks. Live status lines use `liveRegion`. Counters expose their full value to
   TalkBack. Never show stack traces; errors are plain sentences (`ErrorState`).
