# The source is public, so renaming classes protects nothing, and it would make the stack lines in the OCR
# helper's error reports unreadable. R8 still removes unused code and resources.
-dontobfuscate

# ML Kit creates its component registrars by name, from the manifest, with a reflective call of the default
# constructor. The library's own rule keeps only the classes, and R8 removes their constructors, so no text
# recognizer is registered and every scan fails with a NullPointerException in the helper.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
