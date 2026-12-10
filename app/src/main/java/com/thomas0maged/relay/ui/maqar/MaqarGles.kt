package com.thomas0maged.relay.ui.maqar

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.sceneview.math.Position
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The office, drawn with plain GLES.
 *
 * This is the renderer that works on the devices we can measure. A magenta clear on this exact
 * TextureView, at this exact size, came back magenta from the view's own bitmap while Filament on
 * the same surface swapped frames it had not drawn. So the room is drawn the way the control was:
 * one program, one vertex buffer, no engine between the scene and the surface.
 *
 * The room itself is not described here. [boxSpecs] holds the 49 boxes, the grid and the camera,
 * and both renderers read that one list, so the room cannot drift between them.
 */
@Composable
fun MaqarGles(
    scene: MaqarScene,
    modifier: Modifier = Modifier,
    onDrawn: () -> Unit = {},
    onBlank: () -> Unit = {}
) {
    val gl = remember { MaqarGlesGl(scene, onDrawn, onBlank) }
    DisposableEffect(Unit) {
        onDispose { gl.release() }
    }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            TextureView(c).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        gl.start(this@apply, st, w, h)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        gl.resize(w, h)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        gl.stop()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        }
    )
}

private class MaqarGlesGl(
    private val spec: MaqarScene,
    private val onDrawn: () -> Unit,
    private val onBlank: () -> Unit
) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var config: EGLConfig? = null
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var posLoc = -1
    private var colourLoc = -1
    private var mvpLoc = -1
    private var buffer: FloatBuffer? = null
    private var opaqueCount = 0
    private var clearCount = 0
    private var mvp = FloatArray(16)
    private var texture: TextureView? = null
    private var running = false
    private var frames = 0
    private var checked = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            draw()
            if (running) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start(tv: TextureView, st: SurfaceTexture, w: Int, h: Int) {
        texture = tv
        if (display == EGL14.EGL_NO_DISPLAY && !openEgl()) return
        st.setDefaultBufferSize(w, h)
        destroySurface()
        surface = EGL14.eglCreateWindowSurface(
            display, config, Surface(st), intArrayOf(EGL14.EGL_NONE), 0
        )
        if (surface == null || surface == EGL14.EGL_NO_SURFACE) {
            android.util.Log.i("MaqarProbe", "gles: no window surface")
            return
        }
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            android.util.Log.i("MaqarProbe", "gles: makeCurrent failed")
            return
        }
        // The program is built only now, with a context current. Compiling before makeCurrent is
        // what the first run did: glCreateShader returned 0, the info log was empty, and the room
        // stayed blank with nothing to read in the log.
        if (program == 0) buildRoom()
        if (program == 0) return
        android.util.Log.i("MaqarProbe", "gles attached " + w + "x" + h + " boxes=" + (opaqueCount + clearCount))
        if (!running) {
            running = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    fun resize(w: Int, h: Int) {
        if (w > 0 && h > 0) project(w, h)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        destroySurface()
    }

    fun release() {
        stop()
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (program != 0) GLES20.glDeleteProgram(program)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
        program = 0
        context = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
    }

    private fun destroySurface() {
        if (display != EGL14.EGL_NO_DISPLAY && surface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
        }
        surface = EGL14.EGL_NO_SURFACE
    }

    private fun openEgl(): Boolean {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) {
            android.util.Log.i("MaqarProbe", "gles: no display")
            return false
        }
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(display, ver, 0, ver, 1)) {
            android.util.Log.i("MaqarProbe", "gles: eglInitialize failed")
            display = EGL14.EGL_NO_DISPLAY
            return false
        }
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_RENDERABLE_TYPE, 0x0004,
            EGL14.EGL_NONE
        )
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        if (!EGL14.eglChooseConfig(display, attrs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) {
            android.util.Log.i("MaqarProbe", "gles: no config")
            return false
        }
        config = cfgs[0]
        context = EGL14.eglCreateContext(
            display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        if (context == null || context == EGL14.EGL_NO_CONTEXT) {
            android.util.Log.i("MaqarProbe", "gles: no context")
            return false
        }
        return true
    }

    /** Compiles the program and turns the room's boxes into one triangle list. */
    private fun buildRoom() {
        val vs = """
            uniform mat4 uMvp;
            attribute vec3 aPos;
            attribute vec3 aColour;
            varying vec3 vColour;
            void main() {
                vColour = aColour;
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            varying vec3 vColour;
            void main() {
                gl_FragColor = vec4(vColour, 1.0);
            }
        """.trimIndent()
        val v = compile(GLES20.GL_VERTEX_SHADER, vs)
        val f = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        if (v == 0 || f == 0) return
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, v)
        GLES20.glAttachShader(program, f)
        GLES20.glLinkProgram(program)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.i("MaqarProbe", "gles: link failed " + GLES20.glGetProgramInfoLog(program))
            program = 0
            return
        }
        posLoc = GLES20.glGetAttribLocation(program, "aPos")
        colourLoc = GLES20.glGetAttribLocation(program, "aColour")
        mvpLoc = GLES20.glGetUniformLocation(program, "uMvp")

        val boxes = boxSpecs(spec)
        val opaque = ArrayList<BoxSpec>()
        val translucent = ArrayList<BoxSpec>()
        for (b in boxes) {
            if ((b.colour ushr 24) and 0xFF == 0xFF) opaque.add(b) else translucent.add(b)
        }
        opaqueCount = opaque.size
        clearCount = translucent.size
        val data = FloatArray((opaque.size + translucent.size) * 36 * 6)
        var i = 0
        for (b in opaque + translucent) {
            val alpha = ((b.colour ushr 24) and 0xFF) / 255f
            val r = ((b.colour shr 16) and 0xFF) / 255f
            val g = ((b.colour shr 8) and 0xFF) / 255f
            val bl = (b.colour and 0xFF) / 255f
            i = cube(data, i, b.centre.x, b.centre.y, b.centre.z, b.size.x, b.size.y, b.size.z, r, g, bl, alpha)
        }
        val buf = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(data).position(0)
        buffer = buf
        android.util.Log.i(
            "MaqarProbe",
            "gles room: boxes=" + boxes.size + " opaque=" + opaque.size + " clear=" + translucent.size +
                " floats=" + data.size
        )
    }

    private fun compile(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.i("MaqarProbe", "gles: shader failed " + GLES20.glGetShaderInfoLog(sh))
            GLES20.glDeleteShader(sh)
            return 0
        }
        return sh
    }

    private fun draw() {
        if (program == 0 || surface == EGL14.EGL_NO_SURFACE) return
        val tv = texture ?: return
        if (tv.width <= 0 || tv.height <= 0) return
        project(tv.width, tv.height)
        GLES20.glViewport(0, 0, tv.width, tv.height)
        GLES20.glClearColor(0.09f, 0.10f, 0.11f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvp, 0)
        val buf = buffer
        if (buf != null) {
            buf.position(0)
            GLES20.glEnableVertexAttribArray(posLoc)
            GLES20.glVertexAttribPointer(posLoc, 3, GLES20.GL_FLOAT, false, 24, buf)
            buf.position(3)
            GLES20.glEnableVertexAttribArray(colourLoc)
            GLES20.glVertexAttribPointer(colourLoc, 3, GLES20.GL_FLOAT, false, 24, buf)
            // The opaque boxes first, then the see-through plates over them.
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, opaqueCount * 36)
            if (clearCount > 0) {
                GLES20.glEnable(GLES20.GL_BLEND)
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, opaqueCount * 36, clearCount * 36)
                GLES20.glDisable(GLES20.GL_BLEND)
            }
            GLES20.glDisableVertexAttribArray(posLoc)
            GLES20.glDisableVertexAttribArray(colourLoc)
        }
        EGL14.eglSwapBuffers(display, surface)
        frames++
        if (frames == 2) {
            val p = eyeFor(spec.camera, target())
            android.util.Log.i("MaqarProbe", "gles camera at " + p.x + "," + p.y + "," + p.z)
        }
        if (!checked && frames in ATTEMPT_FRAMES) readBack()
    }

    private fun target() = Position(
        spec.camera.target.x, spec.camera.target.y, spec.camera.target.z
    )

    private fun project(w: Int, h: Int) {
        val eye = eyeFor(spec.camera, target())
        val proj = perspective(45.0, w.toDouble() / h.toDouble(), 0.1, 200.0)
        val view = lookAt(
            doubleArrayOf(eye.x.toDouble(), eye.y.toDouble(), eye.z.toDouble()),
            doubleArrayOf(spec.camera.target.x.toDouble(), spec.camera.target.y.toDouble(), spec.camera.target.z.toDouble())
        )
        mvp = multiply(proj, view)
    }

    /** The picture the view is actually showing, read from the view itself. */
    private fun readBack() {
        val tv = texture ?: return
        val got = runCatching { tv.bitmap }
        val bmp: Bitmap? = got.getOrNull()
        if (bmp == null || bmp.width == 0 || bmp.height == 0) {
            android.util.Log.i(
                "MaqarProbe",
                "gles readback failed at frames=" + frames + " avail=" + tv.isAvailable + " err=" + got.exceptionOrNull()
            )
            return
        }
        val seen = HashMap<Int, Int>()
        var total = 0
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                val q = (p and 0xF0F0F0) or ((p shr 4) and 0x0F0F0F)
                seen[q] = (seen[q] ?: 0) + 1
                total++
                x += 8
            }
            y += 8
        }
        val top = seen.values.maxOrNull() ?: 0
        val ink = if (total == 0) 0.0 else (total - top).toDouble() / total
        val dominant = seen.maxByOrNull { it.value }?.key ?: 0
        android.util.Log.i(
            "MaqarProbe",
            "gles ink=" + ink + " colours=" + seen.size + " frames=" + frames +
                " dominant=#" + Integer.toHexString(dominant) + " px=" + bmp.width + "x" + bmp.height
        )
        bmp.recycle()
        if (ink < 0.02) {
            if (frames >= LAST_FRAME) onBlank()
        } else {
            checked = true
            onDrawn()
        }
    }
}

private val ATTEMPT_FRAMES = setOf(2, 4, 6, 10, 20, 40)
private const val LAST_FRAME = 40

/** One box as thirty-six vertices: six faces, two triangles each, shaded by the face's normal. */
private fun cube(
    out: FloatArray,
    start: Int,
    cx: Float,
    cy: Float,
    cz: Float,
    sx: Float,
    sy: Float,
    sz: Float,
    r: Float,
    g: Float,
    b: Float,
    alpha: Float
): Int {
    val hx = sx / 2f
    val hy = sy / 2f
    val hz = sz / 2f
    var i = start
    // A single fixed light: enough for the top faces to read lighter than the sides, which is what
    // makes a box look like a box rather than a flat rectangle.
    val light = doubleArrayOf(-0.35, 0.85, 0.40)
    val len = sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2])
    val lx = (light[0] / len).toFloat()
    val ly = (light[1] / len).toFloat()
    val lz = (light[2] / len).toFloat()

    fun face(nx: Float, ny: Float, nz: Float, a: FloatArray, c: FloatArray, d: FloatArray, e: FloatArray) {
        val lambert = nx * lx + ny * ly + nz * lz
        val shade = 0.45f + 0.55f * (if (lambert < 0f) 0f else lambert)
        val rr = r * shade * alpha
        val gg = g * shade * alpha
        val bb = b * shade * alpha
        for (p in arrayOf(a, c, d, a, d, e)) {
            out[i++] = cx + p[0] * hx
            out[i++] = cy + p[1] * hy
            out[i++] = cz + p[2] * hz
            out[i++] = rr
            out[i++] = gg
            out[i++] = bb
        }
    }

    val n = floatArrayOf(-1f, -1f, -1f)
    val p0 = floatArrayOf(-1f, -1f, -1f)
    val p1 = floatArrayOf(1f, -1f, -1f)
    val p2 = floatArrayOf(1f, 1f, -1f)
    val p3 = floatArrayOf(-1f, 1f, -1f)
    val p4 = floatArrayOf(-1f, -1f, 1f)
    val p5 = floatArrayOf(1f, -1f, 1f)
    val p6 = floatArrayOf(1f, 1f, 1f)
    val p7 = floatArrayOf(-1f, 1f, 1f)
    // front (-z), back (+z), left (-x), right (+x), bottom (-y), top (+y)
    face(0f, 0f, -1f, p0, p1, p2, p3)
    face(0f, 0f, 1f, p5, p4, p7, p6)
    face(-1f, 0f, 0f, p4, p0, p3, p7)
    face(1f, 0f, 0f, p1, p5, p6, p2)
    face(0f, -1f, 0f, p4, p5, p1, p0)
    face(0f, 1f, 0f, p3, p2, p6, p7)
    n[0] = 0f
    return i
}

private fun perspective(fovDeg: Double, aspect: Double, near: Double, far: Double): DoubleArray {
    val f = 1.0 / tan(Math.toRadians(fovDeg) / 2.0)
    val m = DoubleArray(16)
    m[0] = f / aspect
    m[5] = f
    m[10] = (far + near) / (near - far)
    m[11] = -1.0
    m[14] = 2.0 * far * near / (near - far)
    return m
}

private fun lookAt(eye: DoubleArray, target: DoubleArray): DoubleArray {
    val fx = target[0] - eye[0]
    val fy = target[1] - eye[1]
    val fz = target[2] - eye[2]
    val fl = sqrt(fx * fx + fy * fy + fz * fz)
    val nx = fx / fl
    val ny = fy / fl
    val nz = fz / fl
    // up = (0, 1, 0)
    var sx = ny * 0.0 - nz * 1.0
    var sy = nz * 0.0 - nx * 0.0
    var sz = nx * 1.0 - ny * 0.0
    val sl = sqrt(sx * sx + sy * sy + sz * sz)
    sx /= sl; sy /= sl; sz /= sl
    val ux = sy * nz - sz * ny
    val uy = sz * nx - sx * nz
    val uz = sx * ny - sy * nx
    val m = DoubleArray(16)
    m[0] = sx; m[4] = sy; m[8] = sz
    m[1] = ux; m[5] = uy; m[9] = uz
    m[2] = -nx; m[6] = -ny; m[10] = -nz
    m[12] = -(sx * eye[0] + sy * eye[1] + sz * eye[2])
    m[13] = -(ux * eye[0] + uy * eye[1] + uz * eye[2])
    m[14] = (nx * eye[0] + ny * eye[1] + nz * eye[2])
    m[15] = 1.0
    return m
}

private fun multiply(a: DoubleArray, b: DoubleArray): FloatArray {
    val out = FloatArray(16)
    for (c in 0 until 4) {
        for (r in 0 until 4) {
            var sum = 0.0
            for (k in 0 until 4) sum += a[k * 4 + r] * b[c * 4 + k]
            out[c * 4 + r] = sum.toFloat()
        }
    }
    return out
}
