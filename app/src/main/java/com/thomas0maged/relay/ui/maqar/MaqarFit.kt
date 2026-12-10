package com.thomas0maged.relay.ui.maqar

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * How much of the frame the room actually takes, measured instead of estimated.
 *
 * The camera itself is the scene's own numbers again (15 m, 35 degrees, aimed at the meeting
 * table). This file was written to replace them with a computed fit, and the fit was tried on a
 * device and rejected: a 11.400 x 2.800 x 8.400 m room projects about 2.3 times wider than it is
 * tall, so on the 1080 x 2072 surface this renderer gets, filling 85% of the height crops the width
 * by 1.93 times and takes half the meeting table off the right edge, and filling the width needs
 * the camera 41 m away. No yaw gets the crop below 1.78. The measurement is what survives: [halfExtents]
 * projects the room's eight corners and says what fraction of the frame the box covers on each axis,
 * so the renderer can log boxW and boxH and a frame can be checked against arithmetic.
 */
object MaqarFit {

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
}
