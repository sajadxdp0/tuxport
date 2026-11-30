---
name: android-app-workflow
description: Build or change Android app features in this repository while following its module maps, Kotlin and native boundaries, localization, and device quality requirements.
---

# Android app workflow

Use this skill for Android app implementation, UI, build, or quality work in Tuxport.

## Start with the repository's source of truth

- Follow the root `AGENTS.md` and `android/README.md`.
- Resolve affected module IDs in `.agents/MODULES.md`; read each affected `.agents/maps/<module>.md` and `.agents/decisions/<module>.md` before editing. For cross-module changes, read only the additional maps needed to establish the boundary.
- Inspect the current implementation and relevant history before changing behavior. Preserve the existing Android UI toolkit, terminal lifecycle, native/JNI contracts, and other established project choices unless the user asks to change them.
- Keep user-visible Android strings in the localized `res/values*/strings.xml` resources. Preserve accessibility, state restoration, back navigation, and light/dark theme behavior.

## Implement and review

- Keep changes scoped to the feature and its owning module. Update the module map only when implementation changes invalidate mapped facts, following the repository's map-maintenance instructions.
- For UI work, consider phones, tablets, foldables, orientation changes, touch-target size, contrast, and system navigation where they apply to the feature.
- For service, storage, networking, or permission work, preserve lifecycle and privacy boundaries; request permissions only for the feature that needs them and explain their use in context.
- For dependency changes, update the version catalog and the corresponding open-source notices together, as required by `android/README.md`.
- Use the narrowest relevant build or device check from `android/README.md` when the user asks for verification. Report exactly what ran and what remains unverified.
- Treat existing user modifications as out of scope unless the user asks to include them.

## Design and quality references

Use the current Android guidance when the task depends on platform behavior or a design decision:

- [Android app architecture](https://developer.android.com/topic/architecture) recommends layered UI/data boundaries and unidirectional data flow; adapt those ideas to Tuxport's existing architecture rather than introducing layers mechanically.
- [Android core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality) covers adaptive layouts, state preservation, theme support, accessibility, stability, and permission handling.
- [X Engineering: rebuilding x.com](https://blog.x.com/en/engineering/rebuilding-the-global-town-square-from-scratch) describes shared repository instructions, reusable agent skills, automated guardrails, and human review. Apply that workflow pattern where it fits; its web stack choices do not prescribe Android implementation choices.
