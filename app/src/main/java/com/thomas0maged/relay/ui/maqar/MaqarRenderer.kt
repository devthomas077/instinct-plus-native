package com.thomas0maged.relay.ui.maqar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.SceneView
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.Node
import io.github.sceneview.utils.OpenGL
import kotlin.math.cos
import kotlin.math.sin

/**
 * The one door into the renderer.
 *
 * Everything above this file speaks [MaqarScene]; everything below it is Filament. Swapping the
 * engine means replacing this file and nothing else. Nothing is fetched: the geometry is built here,
 * so the room opens with the phone offline.
 *
 * It draws into a [TextureView] rather than the library's SurfaceView. The SurfaceView was attached,
 * sized 1080x2072 and valid, the engine rendered hundreds of frames into its swapchain, and the
 * screen stayed one flat white: a frame callback says nothing about what the screen shows, and the
 * surface's own pixels could not even be copied out of it. A TextureView is composited inside the
 * app's own layer, so what it shows is what the app drew.
 */
/**
 * Which renderer draws the room.
 *
 * Filament is kept, not deleted: on this device it swapped frames it had not drawn, which is a
 * driver fault and not a reason to throw away the proof of where the seam is. If a Filament or
 * driver update changes that, this flag is the whole way back. Plain GLES draws it today because a
 * magenta clear on the same surface, read from the same view, came back magenta.
 *
 * The APK gets smaller without SceneView, but that is a side effect, not the reason.
 */
internal const val MAQAR_FILAMENT = false

@Composable
fun MaqarRenderer(
    scene: MaqarScene,
    modifier: Modifier = Modifier,
    onDrawn: () -> Unit = {},
    onBlank: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val gl = remember { MaqarGl(ctx, scene, onDrawn, onBlank) }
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

                    // The view only runs this when it has taken a frame off the queue, so the count
                    // is the difference between "Filament drew nothing" and "the frame never landed".
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) { gl.updated() }
                }
            }
        }
    )
}

/**
 * Filament, on a TextureView, without the library's view.
 *
 * The objects are made once and the swapchain is made when a surface texture arrives, which is the
 * only moment a swapchain can be made. Every frame is drawn from a Choreographer callback, and the
 * view's own bitmap is read back once after ninety frames: a picture of one colour means the room
 * has nothing in it, and the screen says so instead of showing a white rectangle.
 */
/** Frame numbers at which the view is photographed: early, then further out while it is empty. */
private val ATTEMPTS = setOf(2, 4, 6, 10, 20, 40, 70, 100)
private const val LAST_ATTEMPT = 100

private class MaqarGl(
    private val ctx: Context,
    private val spec: MaqarScene,
    private val onDrawn: () -> Unit,
    private val onBlank: () -> Unit
) {
    private val eglContext = SceneView.createEglContext()
    private val engine: Engine = SceneView.createEngine(eglContext)
    private val materials: MaterialLoader = SceneView.createMaterialLoader(engine, ctx)
    private val renderer: Renderer = SceneView.createRenderer(engine)
    private val scene = SceneView.createScene(engine)
    private val view: View = SceneView.createView(engine)
    private val cameraNode: CameraNode = SceneView.createCameraNode(engine)
    private var light: LightNode? = null
    private var nodes: List<Node> = emptyList()
    private var swapChain: SwapChain? = null
    private var running = false
    private var frames = 0
    private var refused = 0
    private var updates = 0
    private var checked = false
    private var texture: TextureView? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            draw(frameTimeNanos)
            if (running) Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start(tv: TextureView, st: SurfaceTexture, w: Int, h: Int) {
        texture = tv
        if (nodes.isEmpty()) buildScene()
        swapChain?.let { runCatching { engine.destroySwapChain(it) } }
        // The buffer size has to be on the SurfaceTexture before the swapchain is made from it: the
        // raw clear that worked on this same surface set it first, and Filament asked for its
        // buffers while the texture still had no size.
        st.setDefaultBufferSize(w, h)
        swapChain = engine.createSwapChain(Surface(st))
        view.setViewport(Viewport(0, 0, w, h))
        // The camera has no projection until something gives it one: the library's node only sets
        // it when the node is attached to its own view, and this renderer builds the view itself.
        // Without this the camera matrix is identity, every vertex is clipped away, and the frame
        // is empty no matter how right the scene is.
        project(w, h)
        redClear()
        rawProbe(st, w, h)
        android.util.Log.i("MaqarProbe", "texture attached " + w + "x" + h)
        if (!running) {
            running = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    /**
     * An opaque red clear, so an empty frame and a lost frame stop looking the same.
     *
     * The colour is set through reflection because this file must build against whatever Filament
     * the library ships: the object form is tried first, the older array form second, and the log
     * line says which one the engine took. Red in the readback means the renderer presents and the
     * scene is what is empty; no red at all means the frame never lands.
     */
    private fun redClear() {
        val how = runCatching {
            val cls = Class.forName("com.google.android.filament.Renderer\$ClearOptions")
            val opt = cls.getDeclaredConstructor().newInstance()
            cls.getField("clear").setBoolean(opt, true)
            val f = cls.getField("clearColor")
            when (f.type) {
                FloatArray::class.java -> f.set(opt, floatArrayOf(1f, 0f, 0f, 1f))
                DoubleArray::class.java -> f.set(opt, doubleArrayOf(1.0, 0.0, 0.0, 1.0))
                else -> f.set(opt, null)
            }
            renderer.javaClass.getMethod("setClearOptions", cls).invoke(renderer, opt)
            "object"
        }.getOrElse { first ->
            runCatching {
                renderer.javaClass.getMethod(
                    "setClearOptions",
                    DoubleArray::class.java,
                    java.lang.Double.TYPE
                ).invoke(renderer, doubleArrayOf(1.0, 0.0, 0.0), 1.0)
                "array"
            }.getOrElse { second -> "none: " + first + " / " + second }
        }
        android.util.Log.i("MaqarProbe", "red clear via " + how)
    }

    /**
     * The same magenta control as the walk's, but on the app's own surface at the app's own size.
     *
     * A TextureView in the walk takes a GLES clear and reads magenta back. This asks whether this
     * view, at 1080x2072 inside the compose tree, can do the same with no Filament involved. Magenta
     * here means the surface and the readback are fine at the real size and the fault is in the
     * Filament swapchain; nothing here means the surface itself is the problem.
     */
    private fun rawProbe(st: SurfaceTexture, w: Int, h: Int) {
        val dpy = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        if (!android.opengl.EGL14.eglInitialize(dpy, ver, 0, ver, 1)) {
            android.util.Log.i("MaqarProbe", "raw app: no EGL display")
            return
        }
        val attrs = intArrayOf(
            android.opengl.EGL14.EGL_RED_SIZE, 8,
            android.opengl.EGL14.EGL_GREEN_SIZE, 8,
            android.opengl.EGL14.EGL_BLUE_SIZE, 8,
            android.opengl.EGL14.EGL_ALPHA_SIZE, 8,
            android.opengl.EGL14.EGL_RENDERABLE_TYPE, 0x0004,
            android.opengl.EGL14.EGL_NONE
        )
        val cfgs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val n = IntArray(1)
        if (!android.opengl.EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) {
            android.util.Log.i("MaqarProbe", "raw app: no config")
            return
        }
        val cfg = cfgs[0]!!
        val ctx = android.opengl.EGL14.eglCreateContext(
            dpy, cfg, android.opengl.EGL14.EGL_NO_CONTEXT,
            intArrayOf(android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE), 0
        )
        st.setDefaultBufferSize(w, h)
        val surf = android.opengl.EGL14.eglCreateWindowSurface(
            dpy, cfg, Surface(st), intArrayOf(android.opengl.EGL14.EGL_NONE), 0
        )
        if (surf == null || surf == android.opengl.EGL14.EGL_NO_SURFACE ||
            ctx == null || ctx == android.opengl.EGL14.EGL_NO_CONTEXT
        ) {
            android.util.Log.i("MaqarProbe", "raw app: no surface")
            return
        }
        if (!android.opengl.EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) {
            android.util.Log.i("MaqarProbe", "raw app: makeCurrent failed")
            return
        }
        android.opengl.GLES20.glClearColor(1f, 0f, 1f, 1f)
        android.opengl.GLES20.glClear(android.opengl.GLES20.GL_COLOR_BUFFER_BIT)
        val swapped = android.opengl.EGL14.eglSwapBuffers(dpy, surf)
        android.util.Log.i("MaqarProbe", "raw app cleared magenta swapped=" + swapped)
        val tv = texture
        if (tv != null) {
            tv.postDelayed({
                val bmp = runCatching { tv.bitmap }.getOrNull()
                if (bmp == null) {
                    android.util.Log.i("MaqarProbe", "raw app: no bitmap")
                } else {
                    val seen = HashMap<Int, Int>()
                    var total = 0
                    var y = 0
                    while (y < bmp.height) {
                        var x = 0
                        while (x < bmp.width) {
                            val q = bmp.getPixel(x, y)
                            seen[q] = (seen[q] ?: 0) + 1
                            total++
                            x += 16
                        }
                        y += 16
                    }
                    val top = seen.maxByOrNull { it.value }
                    android.util.Log.i(
                        "MaqarProbe",
                        "raw app ink=" + (if (total == 0) 0.0 else (total - (top?.value ?: 0)).toDouble() / total) +
                            " colours=" + seen.size + " dominant=#" + Integer.toHexString(top?.key ?: 0) +
                            " px=" + bmp.width + "x" + bmp.height
                    )
                    bmp.recycle()
                }
                android.opengl.EGL14.eglMakeCurrent(
                    dpy, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE,
                    android.opengl.EGL14.EGL_NO_CONTEXT
                )
                android.opengl.EGL14.eglDestroySurface(dpy, surf)
                android.opengl.EGL14.eglDestroyContext(dpy, ctx)
            }, 1200)
        }
    }

    fun updated() { updates++ }

    fun resize(w: Int, h: Int) {
        view.setViewport(Viewport(0, 0, w, h))
        project(w, h)
    }

    private fun project(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        runCatching {
            cameraNode.camera.setProjection(
                45.0,
                w.toDouble() / h.toDouble(),
                0.1,
                200.0,
                com.google.android.filament.Camera.Fov.VERTICAL
            )
        }.onFailure {
            android.util.Log.i("MaqarProbe", "camera projection failed: " + it)
        }
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        swapChain?.let { runCatching { engine.destroySwapChain(it) } }
        swapChain = null
    }

    fun release() {
        stop()
        nodes.forEach { runCatching { it.destroy() } }
        nodes = emptyList()
        runCatching { light?.destroy() }
        runCatching { engine.destroyView(view) }
        runCatching { engine.destroyScene(scene) }
        runCatching { engine.destroyRenderer(renderer) }
        runCatching { materials.destroy() }
        runCatching { engine.flushAndWait() }
        runCatching { engine.destroy() }
        runCatching { OpenGL.destroyEglContext(eglContext) }
    }

    private fun buildScene() {
        nodes = boxSpecs(spec).map {
            CubeNode(
                engine = engine,
                size = it.size,
                center = it.centre,
                materialInstance = materials.createColorInstance(
                    Color(it.colour),
                    metallic = 0f,
                    roughness = it.roughness
                )
            )
        }
        nodes.forEach { scene.addEntity(it.entity) }
        light = SceneView.createMainLightNode(engine).also { scene.addEntity(it.entity) }
        val environment = SceneView.createEnvironment(engine, isOpaque = true)
        scene.indirectLight = environment.indirectLight
        scene.skybox = environment.skybox
        val target = Position(spec.camera.target.x, spec.camera.target.y, spec.camera.target.z)
        cameraNode.position = eyeFor(spec.camera, target)
        cameraNode.lookAt(target)
        view.scene = scene
        view.camera = cameraNode.camera
        android.util.Log.i(
            "MaqarProbe",
            "scene built: nodes=" + nodes.size + " eye=" + cameraNode.position.x + "," +
                cameraNode.position.y + "," + cameraNode.position.z
        )
    }

    private fun draw(frameTimeNanos: Long) {
        val swap = swapChain ?: return
        if (!renderer.beginFrame(swap, frameTimeNanos)) {
            // A swapchain that is not ready is not a blank room, and the difference matters: this
            // count is the only way to tell "slow" from "stalled" from the log alone.
            refused++
            if (refused <= 3) android.util.Log.i("MaqarProbe", "beginFrame refused #" + refused)
            return
        }
        renderer.render(view)
        renderer.endFrame()
        frames++
        if (frames == 2) {
            val p = cameraNode.worldPosition
            val r = cameraNode.rotation
            android.util.Log.i(
                "MaqarProbe",
                "camera node at " + p.x + "," + p.y + "," + p.z +
                    " rotation " + r.x + "," + r.y + "," + r.z
            )
        }
        // The emulator draws this room at a few frames a second, so a readback that waits for a
        // round number of frames can arrive after the screen has already given up. The first
        // picture is taken as soon as there is one, and it is retried while the room is empty.
        if (!checked && frames in ATTEMPTS) readBack()
    }

    /** The picture the view is actually showing, read from the view itself. */
    private fun readBack() {
        val tv = texture ?: return
        val got = runCatching { tv.bitmap }
        val bmp: Bitmap? = got.getOrNull()
        if (bmp == null) {
            android.util.Log.i(
                "MaqarProbe",
                "view readback failed at frames=" + frames + " avail=" + tv.isAvailable +
                    " size=" + tv.width + "x" + tv.height + " err=" + got.exceptionOrNull()
            )
            return
        }
        if (bmp.width == 0 || bmp.height == 0) {
            android.util.Log.i("MaqarProbe", "view readback empty at frames=" + frames)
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
            "view ink=" + ink + " colours=" + seen.size + " frames=" + frames + " refused=" + refused +
                " updated=" + updates +
                " dominant=#" + Integer.toHexString(dominant) + " px=" + bmp.width + "x" + bmp.height
        )
        bmp.recycle()
        if (ink < 0.02) {
            if (frames >= LAST_ATTEMPT) onBlank()
        } else {
            checked = true
            onDrawn()
        }
    }
}

/** Section 9: the camera stands on the orbit at the spec's elevation and yaw, looking at the target. */
internal fun eyeFor(camera: MaqarCamera, target: Position): Position {
    val elevation = Math.toRadians(camera.elevationDeg.toDouble())
    val yaw = Math.toRadians(camera.yawDeg.toDouble())
    val radius = camera.distance * cos(elevation)
    return Position(
        target.x + (radius * sin(yaw)).toFloat(),
        target.y + (camera.distance * sin(elevation)).toFloat(),
        target.z + (radius * cos(yaw)).toFloat()
    )
}

/** The colour a 12% black overlay would have left, worked out once so it can be drawn opaque. */
internal fun darken(colour: Int, factor: Float): Int {
    val r = ((colour shr 16) and 0xFF) * factor
    val g = ((colour shr 8) and 0xFF) * factor
    val b = (colour and 0xFF) * factor
    return (0xFF shl 24) or
        (r.toInt().coerceIn(0, 255) shl 16) or
        (g.toInt().coerceIn(0, 255) shl 8) or
        b.toInt().coerceIn(0, 255)
}

/** One box of the room: what to draw, where, in what colour. The engine only decides how. */
internal data class BoxSpec(
    val size: Size,
    val centre: Position,
    val colour: Int,
    val roughness: Float = 0.9f
)

/**
 * The room as boxes, with no engine in sight.
 *
 * Both renderers read this list: the Filament path turns each one into a CubeNode, and the GLES
 * path turns each one into thirty-six vertices. One description of the room means the two cannot
 * drift, and a change to the room is a change in one place.
 */
internal fun boxSpecs(scene: MaqarScene): List<BoxSpec> {
    val out = mutableListOf<BoxSpec>()

    fun block(size: Size, centre: Position, colour: Int, roughness: Float = 0.9f) {
        out += BoxSpec(size, centre, colour, roughness)
    }

    val w = scene.floorWidth
    val d = scene.floorDepth
    val cx = w / 2f
    val cz = d / 2f

    // Section 1: the slab, its top face at y = 0, and the 0.600 m grid drawn as 0.010 m strips
    // rather than a texture, which is what the web does.
    // The grid used to be 12% black lines blended over the floor: thirty-three of them, and thirty
    // three of the forty-five boxes in the transparent pass were grid lines. A blended pixel cannot
    // be depth-rejected and has to be read, blended and written, so the cheapest lines in the room
    // were the most expensive pixels in it. The same 12% over this floor, worked out once, is an
    // opaque colour: no blending, no separate draw, and it looks the same.
    val gridPaint = darken(scene.floorColour, 0.88f)

    // Two plates, not one. The room's own slab is 11.400 x 8.400 and it is the light laminate; the
    // ground it stands on runs past the frame in a much darker colour and sits 0.06 m lower, so the
    // room reads as enclosed instead of the floor running to the edge of the screen in the same
    // grey. Without the lower plate the bottom third of the frame was the clear colour, which
    // looked like the room floating over a void; with one light plate it looked like the walls were
    // standing in an empty world.
    block(Size(w + 40f, 0.1f, d + 40f), Position(cx, -0.11f, cz), 0xFF2B2825.toInt())
    block(Size(w, 0.1f, d), Position(cx, -0.05f, cz), scene.floorColour)
    var x = 0f
    while (x <= w + 0.001f) {
        block(Size(0.01f, 0.002f, d), Position(x, 0.001f, cz), gridPaint)
        x += scene.gridPitch
    }
    var z = 0f
    while (z <= d + 0.001f) {
        block(Size(w, 0.002f, 0.01f), Position(cx, 0.001f, z), gridPaint)
        z += scene.gridPitch
    }

    // Section 1: perimeter walls inside the floor edge, 2.800 m high and 0.150 m thick.
    val t = scene.wallThickness
    val h = scene.wallHeight
    val wallY = h / 2f
    // The two near walls are the cutaway, unless the scene asks for a closed room.
    if (!scene.cutaway) block(Size(0.15f, h, d - 2 * t), Position(t / 2f, wallY, cz), scene.wallColour)
    block(Size(0.15f, h, d - 2 * t), Position(w - t / 2f, wallY, cz), scene.wallColour)
    if (!scene.cutaway) block(Size(w, h, t), Position(cx, wallY, d - t / 2f), scene.wallColour)

    // The south wall carries the door at x 0.900-1.800, so it is built in two pieces with a lintel
    // over the opening. The leaf and its frame sit inside the opening.
    val doorFrom = 0.9f
    val doorTo = 1.8f
    val doorH = 2.1f
    block(Size(doorFrom, h, t), Position(doorFrom / 2f, wallY, t / 2f), scene.wallColour)
    block(Size(w - doorTo, h, t), Position((doorTo + w) / 2f, wallY, t / 2f), scene.wallColour)
    block(Size(doorTo - doorFrom, h - doorH, t), Position((doorFrom + doorTo) / 2f, doorH + (h - doorH) / 2f, t / 2f), scene.wallColour)
    block(Size(doorTo - doorFrom - 0.08f, doorH - 0.04f, 0.05f), Position((doorFrom + doorTo) / 2f, (doorH - 0.04f) / 2f, t / 2f), scene.doorColour)
    block(Size(0.06f, doorH, t), Position(doorFrom + 0.03f, doorH / 2f, t / 2f), scene.doorFrameColour)
    block(Size(0.06f, doorH, t), Position(doorTo - 0.03f, doorH / 2f, t / 2f), scene.doorFrameColour)
    block(Size(doorTo - doorFrom, 0.06f, t), Position((doorFrom + doorTo) / 2f, doorH - 0.03f, t / 2f), scene.doorFrameColour)

    // The two window bands are gone. They were 0.020 m panes on the east wall's inner face, and in
    // the frame they read as a black rectangle floating on the wall: the shader writes alpha 1.0, so
    // a "glass" pane is an opaque slab, and the light it was meant to let in comes from the lamp
    // either way. A window that reads as a hole is worse than no window; the wall panel on the
    // south side already does that job.

    // Section 3, the furniture: boxes with the right proportions in the right places. A shell with
    // nothing in it reads as a grey box from any camera, which is what the first frame proved. None
    // of this is detailed and none of it needs to be: a desk is a slab on four legs' worth of
    // silhouette, and a room of them reads as a place before anything is pretty.
    // A shadow is a thin dark plate on the floor, not a shadow map: at this size a real shadow
    // costs a second pass and a depth texture, and what the eye is looking for is only that the
    // desk is standing on the floor rather than hovering over it.
    // 20% black, not 55%: at the old alpha the meeting table's plate covered the rug and read as a
    // black rectangle with furniture on it, which is worse than no contact shadow at all.
    val shadow = 0x333A322C.toInt()

    // The furniture itself is no longer boxes: it is the CC0 models in assets/room, placed by
    // meshInstances(). What stays here is the floor plate each one stands on, because a model
    // dropped into the room with no contact shadow reads as pasted in.
    for (x in listOf(2.4f, 4.2f, 6.0f)) for (z in listOf(2.2f, 4.2f)) {
        block(Size(1.90f, 0.008f, 1.10f), Position(x, 0.006f, z + 0.20f), shadow)
    }
    // The meeting area has a rug under it; a plate on top of that would be a dark rectangle on a
    // grey one, so the rug is the contact and there is no second shadow here.
    block(Size(1.20f, 0.008f, 1.20f), Position(0.85f, 0.006f, 7.55f), shadow)

    // The reception counter stays as boxes: it is two volumes and a top, and a model of it would
    // be a hundred times the triangles for the same three planes.
    block(Size(2.44f, 0.008f, 1.28f), Position(1.85f, 0.006f, 6.90f), shadow)
    block(Size(2.20f, 1.05f, 0.62f), Position(1.85f, 0.525f, 6.70f), 0xFFF3EEEA.toInt())
    block(Size(2.30f, 0.06f, 0.72f), Position(1.85f, 1.08f, 6.70f), 0xFF4A3327.toInt())
    block(Size(0.44f, 0.44f, 0.44f), Position(1.85f, 0.24f, 7.45f), 0xFF3E4248.toInt())

    // Section 3b: the small things, placed off the grid on purpose.
    block(Size(4.20f, 0.004f, 2.80f), Position(8.47f, 0.003f, 7.05f), 0xFF55605C.toInt())   // rug
    block(Size(0.30f, 0.004f, 0.22f), Position(4.05f, 0.753f, 2.05f), 0xFFF7F4EE.toInt())   // papers
    block(Size(0.26f, 0.004f, 0.19f), Position(4.10f, 0.757f, 2.11f), 0xFFEDE8DF.toInt())
    block(Size(0.30f, 0.004f, 0.22f), Position(2.25f, 0.753f, 4.10f), 0xFFF7F4EE.toInt())
    block(Size(0.09f, 0.10f, 0.09f), Position(5.75f, 0.80f, 4.35f), 0xFFB4553F.toInt())     // mug
    block(Size(0.30f, 0.46f, 0.30f), Position(3.30f, 0.23f, 6.55f), 0xFF4A4E52.toInt())     // bin
    block(Size(0.06f, 1.70f, 0.06f), Position(2.55f, 0.85f, 0.50f), 0xFF3A3E42.toInt())     // stand
    block(Size(0.34f, 0.05f, 0.05f), Position(2.55f, 1.66f, 0.50f), 0xFF3A3E42.toInt())

    // A ceiling edge where the two far walls meet the top of the frame. A full ceiling would hide
    // the room from a camera that looks down into it, and an open top is what made the frame read
    // as a model with the lid off: a soffit band gives the walls somewhere to end.
    block(Size(w, 0.10f, 0.80f), Position(cx, h - 0.05f, 0.40f), 0xFFEFEDE9.toInt())
    block(Size(0.80f, 0.10f, d), Position(w - 0.40f, h - 0.05f, cz), 0xFFEFEDE9.toInt())

    // The task board, on the south wall instead of a white rectangle lying on the floor. A pure
    // white 2.550 x 1.500 plane at floor level read as a hole in the geometry, not as a board; a
    // framed panel with empty slots on the far wall reads as a board from this camera.
    block(Size(1.90f, 1.16f, 0.05f), Position(3.60f, 1.62f, t + 0.03f), 0xFF3A2E28.toInt())
    block(Size(1.74f, 1.00f, 0.03f), Position(3.60f, 1.62f, t + 0.06f), 0xFFF2EEE6.toInt())
    for (row in 0 until 3) for (col in 0 until 4) {
        block(
            Size(0.36f, 0.20f, 0.012f),
            Position(3.06f + col * 0.36f, 1.92f - row * 0.28f, t + 0.08f),
            0xFFD8D2C6.toInt()
        )
    }

    // Section 2: the room plates, 0.020 m thick so they sit on the slab without z-fighting.
    for (plate in scene.plates) {
        block(
            Size(plate.width, 0.02f, plate.depth),
            Position(plate.x + plate.width / 2f, 0.011f, plate.z + plate.depth / 2f),
            plate.colour,
            roughness = 0.9f
        )
    }

    return out
}
