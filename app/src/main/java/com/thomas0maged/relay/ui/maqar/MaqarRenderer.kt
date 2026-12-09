package com.thomas0maged.relay.ui.maqar

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Engine
import io.github.sceneview.Scene
import io.github.sceneview.SceneView
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberNodes
import kotlin.math.cos
import kotlin.math.sin

/**
 * The one door into the renderer.
 *
 * Everything above this file speaks [MaqarScene]; everything below it is Filament, through
 * SceneView. Swapping the engine means replacing this file and nothing else. Nothing is fetched:
 * the geometry is built here, so the room opens with the phone offline.
 *
 * Two things here are about the difference between rendering and being seen, which cost a night:
 * the engine can render hundreds of frames into a surface that the screen never shows, so a frame
 * callback is not proof of anything. [onDrawn] is called only after the surface's own pixels have
 * been read back and found to contain more than one colour, and [onBlank] when they have not.
 */
@Composable
fun MaqarRenderer(
    scene: MaqarScene,
    modifier: Modifier = Modifier,
    onDrawn: () -> Unit = {},
    onBlank: () -> Unit = {}
) {
    val engine = rememberEngine()
    val materials = rememberMaterialLoader(engine)
    val nodes = rememberNodes { addAll(build(scene, engine, materials)) }
    val target = Position(scene.camera.target.x, scene.camera.target.y, scene.camera.target.z)
    val eye = eyeFor(scene.camera, target)
    val cameraNode = rememberCameraNode(engine) { position = eye }
    // Orbit and pinch come from the library's own manipulator, aimed at the floor centre.
    val manipulator = rememberCameraManipulator(orbitHomePosition = eye, targetPosition = target)
    val drawn = remember { intArrayOf(0) }
    val viewRef = remember { arrayOfNulls<SceneView>(1) }
    val tvRef = remember { arrayOfNulls<TextureView>(1) }
    val mirror = remember { arrayOfNulls<Surface>(1) }
    val checked = remember { booleanArrayOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }

    // Copies the surface into the TextureView once both exist, which the frame callback can only do
    // after layout has given them a size.
    fun startMirror() {
        val tv = tvRef[0] ?: return
        val v = viewRef[0] ?: return
        val st: SurfaceTexture = tv.surfaceTexture ?: return
        if (mirror[0] != null || !tv.isAvailable || v.width == 0) return
        val s = Surface(st)
        mirror[0] = s
        v.startMirroring(s, 0, 0, v.width, v.height)
        android.util.Log.i("MaqarProbe", "mirror started " + v.width + "x" + v.height)
    }

    // Reads the surface's own pixels. A picture of one colour is a surface with nothing in it, and
    // that is what the screen has to say out loud rather than leave as a white rectangle.
    fun readBack() {
        val v = viewRef[0] ?: return
        if (v.width == 0 || v.height == 0) return
        val w = (v.width / 8).coerceAtLeast(1)
        val h = (v.height / 8).coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(v, bmp, { result ->
                if (result != PixelCopy.SUCCESS) {
                    android.util.Log.i("MaqarProbe", "read back failed " + result)
                } else {
                    val seen = HashMap<Int, Int>()
                    var total = 0
                    var y = 0
                    while (y < h) {
                        var x = 0
                        while (x < w) {
                            val p = bmp.getPixel(x, y)
                            val q = (p and 0xF0F0F0) or ((p shr 4) and 0x0F0F0F)
                            seen[q] = (seen[q] ?: 0) + 1
                            total++
                            x++
                        }
                        y++
                    }
                    val top = seen.values.maxOrNull() ?: 0
                    val ink = if (total == 0) 0.0 else (total - top).toDouble() / total
                    android.util.Log.i("MaqarProbe", "surface ink=" + ink + " colours=" + seen.size)
                    if (ink < 0.02) onBlank() else onDrawn()
                }
            }, main)
        } catch (e: Throwable) {
            android.util.Log.i("MaqarProbe", "read back threw " + e)
        }
    }
    Box(modifier) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            materialLoader = materials,
            childNodes = nodes,
            cameraNode = cameraNode,
            cameraManipulator = manipulator,
            // The camera node's world transform is only committed once the view exists, so the aim
            // is set there rather than in the builder, where it would be computed from the origin.
            onViewCreated = {
                viewRef[0] = this
                cameraNode.lookAt(target)
                android.util.Log.i(
                    "MaqarProbe",
                    "view created: nodes=" + nodes.size + " eye=" + eye.x + "," + eye.y + "," + eye.z
                )
            },
            onFrame = {
                drawn[0]++
                if (drawn[0] == 2) {
                    val p = cameraNode.worldPosition
                    val r = cameraNode.rotation
                    android.util.Log.i(
                        "MaqarProbe",
                        "camera node at " + p.x + "," + p.y + "," + p.z +
                            " rotation " + r.x + "," + r.y + "," + r.z
                    )
                }
                if (drawn[0] == 3) startMirror()
                if (drawn[0] == 90 && !checked[0]) {
                    checked[0] = true
                    readBack()
                }
                if (drawn[0] % 300 == 0) {
                    val v = viewRef[0]
                    android.util.Log.i(
                        "MaqarProbe",
                        "frames=" + drawn[0] + " attached=" + (v?.isAttachedToWindow) +
                            " size=" + (v?.width ?: -1) + "x" + (v?.height ?: -1) +
                            " surfaceValid=" + (v?.holder?.surface?.isValid) +
                            " mirrored=" + (mirror[0] != null)
                    )
                }
            }
        )
        // The library can copy its surface into another one. A TextureView is drawn in the app's own
        // layer, so it is visible on screen and in a screenshot without the compositor having to
        // sample a separate surface layer.
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c -> TextureView(c).also { tvRef[0] = it } }
        )
    }

}

/** Section 9: the camera stands on the orbit at the spec's elevation and yaw, looking at the target. */
private fun eyeFor(camera: MaqarCamera, target: Position): Position {
    val elevation = Math.toRadians(camera.elevationDeg.toDouble())
    val yaw = Math.toRadians(camera.yawDeg.toDouble())
    val radius = camera.distance * cos(elevation)
    return Position(
        target.x + (radius * sin(yaw)).toFloat(),
        target.y + (camera.distance * sin(elevation)).toFloat(),
        target.z + (radius * cos(yaw)).toFloat()
    )
}

private fun build(scene: MaqarScene, engine: Engine, materials: MaterialLoader): List<Node> {
    val out = mutableListOf<Node>()

    fun block(size: Size, centre: Position, colour: Int, roughness: Float = 0.9f) {
        out += CubeNode(
            engine = engine,
            size = size,
            center = centre,
            materialInstance = materials.createColorInstance(Color(colour), metallic = 0f, roughness = roughness)
        )
    }

    val w = scene.floorWidth
    val d = scene.floorDepth
    val cx = w / 2f
    val cz = d / 2f

    // Section 1: the slab, its top face at y = 0, and the 0.600 m grid drawn as 0.010 m strips
    // rather than a texture, which is what the web does.
    block(Size(w, 0.1f, d), Position(cx, -0.05f, cz), scene.floorColour)
    var x = 0f
    while (x <= w + 0.001f) {
        block(Size(0.01f, 0.002f, d), Position(x, 0.001f, cz), scene.gridColour)
        x += scene.gridPitch
    }
    var z = 0f
    while (z <= d + 0.001f) {
        block(Size(w, 0.002f, 0.01f), Position(cx, 0.001f, z), scene.gridColour)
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

    // Two window bands, 1.600 x 1.200 m with a 0.900 m sill. The spec puts them on the north wall,
    // which is a cutaway wall in this view, so they live on the east wall instead: same size, same
    // sill, and in frame at the spec's angle. Panes on the wall's inner face, not holes in it.
    for (from in listOf(1.2f, 5.6f)) {
        block(Size(0.02f, 1.2f, 1.6f), Position(w - t - 0.01f, 1.5f, from + 0.8f), scene.glassColour, roughness = 0.2f)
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
