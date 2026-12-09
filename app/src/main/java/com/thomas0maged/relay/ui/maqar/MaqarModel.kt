package com.thomas0maged.relay.ui.maqar

/**
 * The المقر as plain data, not as drawing calls.
 *
 * This file knows nothing about Filament, SceneView, Compose or any other engine: the renderer is
 * the only place that does, so the engine can be swapped behind [MaqarRenderer] without touching
 * the app. Numbers come from the office scene spec v1 (sections 1, 2 and 9), which was read from
 * the live web build: metres, right-handed, +Y up, origin at the south-west corner of the floor
 * slab, +X east, +Z north.
 */
data class Vec3(val x: Float, val y: Float, val z: Float)

/**
 * Where the camera sits, in the spec's terms: a target on the floor, a distance, and the web
 * build's elevation and yaw. Section 9 also allows a perspective walkable view, which is what an
 * orbit needs; the orthographic original cannot orbit.
 */
data class MaqarCamera(
    val target: Vec3 = Vec3(5.7f, 0.6f, 4.2f),
    val distance: Float = 13f,
    val elevationDeg: Float = 32f,
    val yawDeg: Float = -42f
)

/**
 * A flat plate on the floor: a room or the task board in this phase. [x] and [z] are the
 * south-west corner in metres, [colour] is 0xAARRGGBB and its alpha carries the web's fill
 * transparency (3% for a room plate, opaque for the board).
 */
data class MaqarPlate(
    val id: String,
    val label: String,
    val x: Float,
    val z: Float,
    val width: Float,
    val depth: Float,
    val colour: Int
)

/**
 * Everything the renderer needs to draw. The shell numbers are the spec's: a 11.400 x 8.400 m slab
 * with a 2.800 m wall inside its edge, a 0.900 x 2.100 m door in the south wall and two window
 * bands in the north wall. Walls, door and windows are marked "NOT in web" in the spec and are new
 * geometry there; without them the scene is a floating plate.
 */
data class MaqarScene(
    val floorWidth: Float = 11.4f,
    val floorDepth: Float = 8.4f,
    // PROBE: mid grey, so a lit floor cannot read as pure white. Back to 0xFFFBF8F5 once the frame
    // shows the office.
    val floorColour: Int = 0xFF808080.toInt(),
    val gridPitch: Float = 0.6f,
    // The web draws the grid at 5% alpha on a 1000 x 520 px stage. At phone size the same alpha is
    // invisible, so the native frame carries it at 24%: the line is the same colour, only legible.
    val gridColour: Int = 0x3D251F21,
    val wallHeight: Float = 2.8f,
    val wallThickness: Float = 0.15f,
    val wallColour: Int = 0xFFF3EEEA.toInt(),
    val doorColour: Int = 0xFFFBF8F5.toInt(),
    val doorFrameColour: Int = 0xFF4D3533.toInt(),
    val glassColour: Int = 0x4DBFD3D8,
    val plates: List<MaqarPlate> = emptyList(),
    val camera: MaqarCamera = MaqarCamera(),
    /**
     * A room seen from above has to lose the two walls nearest the camera, or they hide the floor
     * they are meant to enclose. From the spec's 32 degrees and 13 m the camera sits outside the
     * north-west corner: the north wall's top edge cuts the floor off at z 5.900, which is exactly
     * where the three rooms are, so with all four walls the frame is a blank wall instead of an
     * office. The south wall (with the door) and the east wall stay: they are the far walls, and
     * their inner faces are what make it read as a room.
     */
    val cutaway: Boolean = true
)

/** The scene as the spec describes it, phase one: shell and rooms. */
object MaqarSpec {

    /**
     * Section 2, the three room plates, at their measured corners and sizes. The meeting room is
     * the web's 1.500 m deep: the spec recommends raising it to 3.000 m, but at this floor layout
     * that depth runs into the department zones (they reach z 5.850, and 3.000 m from the north
     * wall starts at z 4.800), so it stays as measured until the zones move.
     */
    fun rooms(): List<MaqarPlate> = listOf(
        MaqarPlate("reception", "الاستقبال", 0.600f, 6.300f, 2.550f, 1.500f, 0x26251F21),
        MaqarPlate("meeting", "غرفة الاجتماعات", 6.150f, 6.300f, 4.650f, 1.500f, 0x26251F21),
        MaqarPlate("board", "لوحة المهام", 3.375f, 6.300f, 2.550f, 1.500f, 0xFFFFFFFF.toInt())
    )

    fun scene(): MaqarScene = MaqarScene(plates = rooms())
}
