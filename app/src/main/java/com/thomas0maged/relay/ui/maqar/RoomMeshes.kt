package com.thomas0maged.relay.ui.maqar

import android.content.res.AssetManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * The real furniture: CC0 models from Poly Haven, flattened to triangles by tools/ph_convert.py.
 *
 * The room draws with one program and no texture units, so what it needs from a model is a triangle
 * soup with a normal and a colour, in metres, standing on y = 0. The converter bakes exactly that
 * into assets/room/<id>.bin: six floats per vertex, position then normal, 24 bytes, no indices, no
 * textures. The colour is ours and comes from the palette in the converter, because a texture
 * cannot survive this path and a white chair would read as a bug.
 *
 * The boxes in [boxSpecs] stay: walls, floor, ceiling band, counter and the small props are cheaper
 * as boxes, and the room still reads as one space because both lists are placed in the same metres.
 */
internal data class MeshInstance(
    val id: String,
    val x: Float,
    val y: Float,
    val z: Float,
    val colour: Int,
    val rotY: Float = 0f,
    val scale: Float = 1f
)

// The palette, copied from the converter's table and from each model's json, because the vertex
// buffer carries a colour and the model files carry only geometry and normals.
private const val DESK = 0xFFD8BE96.toInt()
private const val DARK = 0xFF3E4248.toInt()
private const val WOOD = 0xFFC9AE87.toInt()
private const val STEEL = 0xFF4A4E52.toInt()
private const val LEAF = 0xFF3E7C4A.toInt()
private const val BOARD = 0xFFE4E1DB.toInt()

/** Where each model stands, in the spec's metres. Uneven on purpose: nothing sits on the grid. */
internal fun meshInstances(): List<MeshInstance> = buildList {
    // Six desks in the open half of the floor, each with its own chair pushed in at an angle: the
    // desks are the far side of the room from the camera, so they fill the top of the frame.
    for (x in listOf(2.4f, 4.2f, 6.0f)) for (z in listOf(2.2f, 4.2f)) {
        add(MeshInstance("metal_office_desk", x, 0f, z, DESK))
        add(MeshInstance("modern_arm_chair_01", x + 0.10f, 0f, z + 0.80f, DARK, rotY = 3.05f))
    }
    // The meeting table and its six chairs: the thing the camera is aimed at, in the north-east
    // quarter where the spec puts the meeting room.
    add(MeshInstance("round_wooden_table_01", 8.47f, 0f, 7.05f, WOOD))
    for (x in listOf(7.55f, 8.47f, 9.35f)) for (z in listOf(6.20f, 7.90f)) {
        add(MeshInstance("plastic_monobloc_chair_01", x, 0f, z, DARK, rotY = if (z < 7.0f) 0f else 3.14f))
    }
    // The south-east quarter: two shelf units against the east wall and a plant in the corner, so
    // that corner is not a bare grid.
    add(MeshInstance("steel_frame_shelves_01", 10.85f, 0f, 2.60f, STEEL, rotY = 1.57f))
    add(MeshInstance("steel_frame_shelves_01", 10.85f, 0f, 4.60f, STEEL, rotY = 1.57f))
    add(MeshInstance("potted_plant_04", 10.55f, 0f, 0.95f, LEAF))
    // The north-west quarter: the plant beside the reception counter, and the board standing on
    // the floor against the south wall instead of a rectangle floating off it.
    add(MeshInstance("potted_plant_04", 0.85f, 0f, 7.55f, LEAF))
    add(MeshInstance("standing_chalkboard_01", 4.20f, 0f, 1.15f, BOARD))
    add(MeshInstance("wall_clock", 6.30f, 2.15f, 0.20f, DARK))
}

/** One model's triangles, six floats per vertex: x y z nx ny nz, as the converter wrote it. */
internal fun loadMesh(assets: AssetManager, id: String): FloatArray? = try {
    val bytes = assets.open("room/$id.bin").use { it.readBytes() }
    val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    FloatArray(fb.remaining()).also { fb.get(it) }
} catch (e: Exception) {
    null
}

/**
 * Every instance's triangles in one array, already placed: the renderer uploads this once and draws
 * it in a single call. A model that is missing from the APK is skipped rather than crashing the
 * room, and the count that came out is logged so a missing file is visible in the walk's logcat.
 */
internal class MeshSoup(
    val data: FloatArray,
    val vertices: Int,
    val missing: List<String>
)

internal fun buildMeshSoup(assets: AssetManager, instances: List<MeshInstance> = meshInstances()): MeshSoup {
    val cache = HashMap<String, FloatArray?>()
    val missing = mutableListOf<String>()
    var total = 0
    val sources = instances.map { inst ->
        val mesh = cache.getOrPut(inst.id) { loadMesh(assets, inst.id) }
        if (mesh == null) {
            if (!missing.contains(inst.id)) missing.add(inst.id)
            null
        } else {
            total += mesh.size / 6 * 9
            mesh to inst
        }
    }
    val out = FloatArray(total)
    var i = 0
    for (pair in sources) {
        if (pair == null) continue
        val (mesh, inst) = pair
        val c = cos(inst.rotY)
        val s = sin(inst.rotY)
        val k = inst.scale
        val r = ((inst.colour shr 16) and 0xFF) / 255f
        val g = ((inst.colour shr 8) and 0xFF) / 255f
        val b = (inst.colour and 0xFF) / 255f
        var v = 0
        while (v < mesh.size) {
            val px = mesh[v] * k
            val py = mesh[v + 1] * k
            val pz = mesh[v + 2] * k
            val nx = mesh[v + 3]
            val ny = mesh[v + 4]
            val nz = mesh[v + 5]
            out[i++] = inst.x + px * c + pz * s
            out[i++] = inst.y + py
            out[i++] = inst.z - px * s + pz * c
            out[i++] = nx * c + nz * s
            out[i++] = ny
            out[i++] = -nx * s + nz * c
            out[i++] = r
            out[i++] = g
            out[i++] = b
            v += 6
        }
    }
    return MeshSoup(out, i / 9, missing)
}
