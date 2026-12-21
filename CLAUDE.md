# Stash Optimizer: instructions for Claude
- Read ARCHITECTURE.md first. It holds the code map, data sources, known issues, design decisions and roadmap.
- Always: commit and push every set of changes to `main` with a descriptive message (what changed and why), so history shows clear progress.
- Update ARCHITECTURE.md in the same commit whenever the code, roadmap or design decisions change.
- Never commit signing keys or keystore.properties.
- Every new app version gets a GitHub Release: add the signed APK to `releases/` and its notes to `releases/notes/<version>.md`, push to main; the Release workflow publishes it (see ARCHITECTURE.md Conventions).
- UI and UX: always think like an Apple UX and UI designer. Follow Apple's Human Interface Guidelines (clarity, deference, depth; native-feeling patterns, generous spacing, clear hierarchy, sheets over new screens, minimal chrome), carried over to Compose.
- Bugs and feature ideas R mentions go into the current plan document (a Claude Doc, linked from the ARCHITECTURE.md roadmap) and the roadmap, not just chat replies. Don't change app code for them until R says to implement. Current plan: 2.2, https://claude.ai/artifact/5CgDH9tembB5ytoUQHBGz7
- Implementing a plan: split its items into batches of 3 with roughly equal total work (size S = 1, M = 2, L = 3; the last batch may be smaller), write the batch table into the plan doc, implement one batch at a time, and start the next batch only when R says "next". Each batch ends with tests passing, a push to main and a signed preview APK; only the plan's final version gets a GitHub Release.
