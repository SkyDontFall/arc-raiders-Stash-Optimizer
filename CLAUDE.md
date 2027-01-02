# Stash Optimizer: instructions for Claude
- Read ARCHITECTURE.md first. It holds the code map, data sources, known issues, design decisions and roadmap.
- Always work on a branch and open a pull request. Never commit or push directly to `main` (R, 2027-01-02). Commit and push every set of changes to the branch with a descriptive message (what changed and why), so history shows clear progress.
- Update ARCHITECTURE.md in the same commit whenever the code, roadmap or design decisions change.
- Never commit signing keys or keystore.properties.
- Every new app version gets a GitHub Release: add the signed APK to `releases/` and its notes to `releases/notes/<version>.md` in the pull request; the Release workflow publishes it when that is merged to `main` (see ARCHITECTURE.md Conventions).
- UI and UX: always think like an Apple UX and UI designer. Follow Apple's Human Interface Guidelines (clarity, deference, depth; native-feeling patterns, generous spacing, clear hierarchy, sheets over new screens, minimal chrome), carried over to Compose.
- Bugs and feature ideas R mentions go into the current plan document (a Claude Doc, linked from the ARCHITECTURE.md roadmap) and the roadmap, not just chat replies. Don't change app code for them until R says to implement. Current plan: 2.5 (item 1 shipped in v2.4.1), https://claude.ai/artifact/M3j8Fhsed8vfqCTbS4Z7vd (docs/PLAN-2.5.md)
