package com.thomas0maged.relay.ui.maqar

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Where the camera stands, worked out from the room instead of picked by eye.
 *
 * Two numbers used to decide the whole frame: 15 m and 35 degrees. They were chosen by looking at
 * a picture, adjusted by looking at another picture, and they meant nothing on a screen of a
 * different shape. This file replaces the distance with arithmetic: take the room's own box,
 * project its eight corners, and stand the camera where the projected box fills [FILL] of the
 * frame along the axis a wide room can actually fill. The angles stay the design's; the distance
 * is computed for the aspect in front of it, so a phone and a desktop get the same rule rather
 * than the same number.
 *
 * Why the height and not "the shorter side": the box is 11.400 x 2.800 x 8.400 m, and at a 35
 * degree elevation it projects about 2.6 times wider than it is tall. On the 1080 x 2072 surface
 * this renderer actually gets, filling 85% of the width needs a 99 degree vertical field of view
 * at 15 m, or a camera 40 m away. Neither is a room. The height is the axis a wide box can fill on
 * any aspect, so that is what [cameraFor] solves for, and [halfExtents] reports both numbers so the
 * frame can be checked against the arithmetic instead of against an opinion.
 */
object MaqarFit {

    /** How much of the frame the room's box should take along the axis it is fitted on. */
    const val FILL = 0.85

    /** The vertical field of view the renderer projects with. */
    const val FOV_DEG = 45.0

    /** The room's own box: the slab from its south-west corner up to the tops of the walls. */
    fun corners(scene: MaqarScene): List<Vec3> {
        val out = ArrayList<Vec3>(8)
        for (x in floatArrayOf(0f, scene.floorWidth)) {
            for (y in floatArrayOf(0f, scene.wallHeight)) {
                for (z in floatArrayOf(0f, scene.floorDepth)) {
                    out += Vec3(x, y, z)
                }
            }
        }
        return out
    }

    /** The middle of that box: the point the camera aims at so the room sits centred. */
    fun boxCentre(scene: MaqarScene): Vec3 =
        Vec3(scene.floorWidth / 2f, scene.wallHeight / 2f, scene.floorDepth / 2f)

    private class Orbit(val eye: Vec3, val forward: DoubleArray, val right: DoubleArray, val up: DoubleArray)

    private fun orbit(target: Vec3, distance: Float, elevationDeg: Float, yawDeg: Float): Orbit {
        val elevation = Math.toRadians(elevationDeg.toDouble())
        val yaw = Math.toRadians(yawDeg.toDouble())
        val radius = distance * cos(elevation)
        val eye = Vec3(
            (target.x + radius * sin(yaw)).toFloat(),
            (target.y + distance * sin(elevation)).toFloat(),
            (target.z + radius * cos(yaw)).toFloat()
        )
        var fx = (target.x - eye.x).toDouble()
        var fy = (target.y - eye.y).toDouble()
        var fz = (target.z - eye.z).toDouble()
        val fl = Math.sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-6)
        fx /= fl; fy /= fl; fz /= fl
        // Right is forward crossed with world up, which is the same basis the renderer's lookAt
        // builds: -fz, 0, fx normalised.
        var rx = -fz
        var rz = fx
        val rl = Math.sqrt(rx * rx + rz * rz).coerceAtLeast(1e-6)
        rx /= rl; rz /= rl
        // up = right x forward, written out.
        val upx = 0.0 * fz - rz * fy
        val upy = rz * fx - rx * fz
        val upz = rx * fy - 0.0 * fx
        return Orbit(
            eye,
            doubleArrayOf(fx, fy, fz),
            doubleArrayOf(rx, 0.0, rz),
            doubleArrayOf(upx, upy, upz)
        )
    }

    /**
     * The projected box's half-extent on each axis, in normalised device coordinates where 1.0 is
     * the edge of the frame. So 0.85 means the box reaches 85% of the way out on that axis.
     */
    fun halfExtents(
        scene: MaqarScene,
        target: Vec3,
        distance: Float,
        elevationDeg: Float,
        yawDeg: Float,
        aspect: Double,
        fovDeg: Double = FOV_DEG
    ): DoubleArray {
        val o = orbit(target, distance, elevationDeg, yawDeg)
        val tanV = tan(Math.toRadians(fovDeg / 2.0))
        val tanH = tanV * aspect
        var hx = 0.0
        var hy = 0.0
        for (c in corners(scene)) {
            val relx = c.x - o.eye.x
            val rely = c.y - o.eye.y
            val relz = c.z - o.eye.z
            val z = relx * o.forward[0] + rely * o.forward[1] + relz * o.forward[2]
            if (z <= 0.05) return doubleArrayOf(9.0, 9.0)
            val x = relx * o.right[0] + rely * o.right[1] + relz * o.right[2]
            val y = relx * o.up[0] + rely * o.up[1] + relz * o.up[2]
            hx = kotlin.math.max(hx, abs(x / z) / tanH)
            hy = kotlin.math.max(hy, abs(y / z) / tanV)
        }
        return doubleArrayOf(hx, hy)
    }

    /**
     * The camera for one aspect: aimed at the middle of the room, on the design's elevation and
     * yaw, at the distance where the box's projected height is [fill] of the frame. Found by
     * bisection because the projected extent falls steadily as the camera pulls back, which is all
     * a solve needs.
     */
    fun cameraFor(
        scene: MaqarScene,
        aspect: Double,
        fill: Double = FILL,
        elevationDeg: Float = scene.camera.elevationDeg,
        yawDeg: Float = scene.camera.yawDeg
    ): MaqarCamera {
        val centre = boxCentre(scene)
        var near = 0.5f
        var far = 300f
        repeat(48) {
            val mid = (near + far) / 2f
            val e = halfExtents(scene, centre, mid, elevationDeg, yawDeg, aspect)
            if (e[1] > fill) near = mid else far = mid
        }
        return MaqarCamera(target = centre, distance = far, elevationDeg = elevationDeg, yawDeg = yawDeg)
    }
}
