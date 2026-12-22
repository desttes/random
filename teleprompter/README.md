# Teleprompter

A personal Android teleprompter with a built-in camera. The script is drawn over the camera preview (never in the
video), follows your voice, and holds still when you go off script. Speech recognition is offline (Vosk).

- `core/`: script parsing and voice following, plain Kotlin with tests
- `app/`: the Android app

Build:

    ./get-model.sh                 # once, downloads the speech model
    gradle :app:assembleDebug      # needs the Android SDK
    CORE_ONLY=1 gradle :core:test  # tests, no Android SDK needed

Videos are saved in `Movies/Teleprompter`. Tap a word to move there by hand. Text in [brackets] is a note.
