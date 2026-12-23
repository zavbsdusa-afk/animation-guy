# Z-Frame Studio (Android, Kotlin + Jetpack Compose)

Open this folder in Android Studio (Koala or newer), let Gradle sync, run on a device or emulator (Android 10+).

## Layout
- `Doc.kt`    document model, drawing engine, undo/redo, onion skin renderer, persistence
- `Store.kt`  project list, rename, duplicate, delete
- `Home.kt`   project dashboard and New Project dialog
- `Editor.kt` canvas with pinch zoom and pan, tools, layers, timeline, preview, PNG export
- Projects are saved in app storage: `project.json` plus one PNG per drawing (named by id), `thumb.png` for the dashboard.

## Status: stage 1
Done: dashboard, drawing tools (brush, pencil, eraser, fill, eyedropper), color, size, opacity, undo/redo,
frames (add, duplicate, delete, hold, reorder not yet), playback with fps, onion skin (count and opacity), grid,
layers (add, duplicate, delete, rename, hide, lock, reorder, merge down, opacity), autosave, PNG frame export.

Not done yet: GIF and MP4 export, audio tracks, lasso/transform/text/shapes, rulers, reference images,
frame drag-reorder and multi-select, frame groups, blend modes, project import, lazy loading for very long films.
