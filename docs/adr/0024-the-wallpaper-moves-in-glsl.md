---
status: accepted
date: 2026-11-09
---

# The wallpaper moves in GLSL, and a user can bring their own

AGSL stands still at GLSL ES 1.0: no derivatives, no loops of a length known only at run time, no feedback. Nothing from Shadertoy or ShaderEditor pasted in.

## Decision

1. **Two moving kinds**: Video, and Shader. A shader is the user's own text, a shipped scene or an imported one
   ([0066](0066-a-shader-wallpaper-rests-until-something-wakes-it.md)).
2. **Shaders are drawn with OpenGL ES 3** on a surface behind the window. Glass stays in AGSL inside the window.
3. **The contract is Shadertoy's**, with ShaderEditor's names as aliases and a few of the launcher's own. It is the best documented one there is, and it
   compiles unchanged.
4. **It is still the home screen.** A shader is applied only after it has compiled and drawn out of sight. Heavy frames lower its quality, a context lost twice within 10 s
   puts the photo back, and so does a start after one that never ran for 3 s.
