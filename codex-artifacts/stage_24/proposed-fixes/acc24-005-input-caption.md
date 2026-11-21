> Текущий статус:исправлено отдельным согласованным big-font-scale-hint-issue; на кандидат02 release-повтор Passed. Текст ниже — первоначальное предложение и история NotReady кандидат01. Реализовано однострочное сокращение префикса с сохранением буквы, а не увеличение высоты для двух строк.

# ACC24-005 — English city-input caption overlays the entered city

Status: confirmed product UI defect, blocks Stage24 Ready. Product fix not applied.

## Reproduction and evidence

Compact API24:720x1280px/320dpi (360x640dp), font_scale1.5, English, open IME. Start a game requiring w; type Wamba. Screenshot: build/acceptance/stage_24/candidate-01/compact/068-en-long-country-input.png. The caption wraps as City starting with / 'w'; its opaque background cuts through the Wamba glyphs and clear control. The same defect is visible after acceptance with the empty editor in070-en-country-visible-font150.png. RU/UK input screenshots014/036 do not have this wrapping/overlay.

The input still accepts the city (semantic smoke passed), so semantic presence alone was insufficient. Visual review changes Compact-en from preliminary Passed to Failed; preserve both original observations. This is not the permitted scrolling that moves history above the viewport in layout C.

## Cause confirmed in source

GameContent.kt:95-98 measures inputLabel without the actual available input width and calculates labelHalfHeight from that single-line measurement. The custom overlaid Text at168-172 is rendered in a constrained weighted column, has no maxLines and uses an opaque background. At150% its English label becomes two lines, while the editor top padding still reserves only half the unconstrained single-line height. The overlaid label covers the editable text region.

## Proposed bounded correction (requires authorization)

Make label measurement and placement use the actual input-column constraints, and reserve sufficient space so a wrapped caption/background cannot intersect the editable text or clear control. Keep the caption always on the outline, the required letter readable, full accessible description, existing font/style, square Submit matched to the field and equal horizontal margins. Do not simply ellipsize away the required letter. Do not modify game/search/AI/catalog/IME cache policy.

Add a focused regression for narrow width/font150%/English caption with nonempty input and clear control; demonstrate failure before the fix and pass afterwards. Repeat only Compact affected UI and related input geometry checks for RU/UK/EN at normal and150% font, preserving the original images. Existing signed candidate is unchanged until a product fix is approved. Any resulting APK becomes a new candidate and must have affected checks plus final smoke repeated.

## Current decision

Stage24 remains NotReady with Compact-en Failed. Standard six release parties, phone six parties, catalog and runtime measurements remain evidence for unchanged candidate01. No UI change is authorized by the acceptance task itself. Await user decision on a separate fix.

## Signed release confirmation

Candidate01 signed release reproduces the same overlap on Compact API24/font150%. Required letter was o; entering Wamba without Submit still reproduces, so the matching move letter is not a prerequisite. Evidence: build/acceptance/stage_24/candidate-01/compact-release-repro/021-en-release-caption-overlap.png. Original AVD snapshot/font1.3 restored and own emulator stopped afterwards. Product correction remains unapplied.
