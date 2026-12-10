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
    // Pulled back and turned a little further east than the spec's section 9 view: at 13 m the
    // meeting table and its six chairs sat outside the frame, so the room read as a grid of desks
    // instead of one space with two areas.
    // Aimed at the meeting table rather than at the middle of the floor: the table and its chairs
    // are the subject now that the room has real furniture, and the desks read behind them.
    val target: Vec3 = Vec3(7.5f, 0.55f, 6.10f),
    // Closer and lower on main's note that the room sat in a corner of the frame with the
    // ground it stands on filling the band below it: at 35 degrees and 15 m the near ground
    // took the lower quarter of the screen. The aim point is unchanged, because moving it to
    // the middle of the floor pushes the meeting table and its far chair off the right edge.
    val distance: Float = 13.5f,
    val elevationDeg: Float = 26f,
    val yawDeg: Float = -30f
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
    // The floor is a warm laminate and the walls are a cool light grey: the same matte white on both
    // is what made the room read as one cast object.
    val floorColour: Int = 0xFFE7DCCB.toInt(),
    val gridPitch: Float = 0.6f,
    // The web draws the grid at 5% alpha on a 1000 x 520 px stage. At phone size the same alpha is
    // invisible, so the native frame carries it at 24%: the line is the same colour, only legible.
    // Halved again on main's note: at 24% the grid was still the loudest thing in the frame and
    // fought the furniture. The lines are the same colour, only quieter.
    val gridColour: Int = 0x1F251F21,
    val wallHeight: Float = 2.8f,
    val wallThickness: Float = 0.15f,
    val wallColour: Int = 0xFFE9E7E3.toInt(),
    val doorColour: Int = 0xFFFBF8F5.toInt(),
    val doorFrameColour: Int = 0xFF4D3533.toInt(),
    val glassColour: Int = 0x66CFE3EE,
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
        // The task board is not a floor plate any more: a white plane at floor level read as a hole
        // in the geometry. It is a framed panel on the south wall now, drawn in boxSpecs.
        MaqarPlate("board", "لوحة المهام", 3.375f, 6.300f, 2.550f, 1.500f, 0x00000000)
    )

    fun scene(): MaqarScene = MaqarScene(plates = rooms())
}
