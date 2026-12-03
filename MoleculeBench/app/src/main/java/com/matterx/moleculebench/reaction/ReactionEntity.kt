package com.matterx.moleculebench.reaction

import com.matterx.moleculebench.molecule.BOND_RADIUS_A
import com.matterx.moleculebench.molecule.FALLBACK
import com.matterx.moleculebench.molecule.STYLES
import com.matterx.moleculebench.molecule.SharedResources
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Plays a computed reaction path: atoms move smoothly between frames (linear interpolation of the
 * NEB images), and every bond that exists in any frame has its own cylinder, shown only in the frames
 * where the two atoms are bonded. [targetSizeM] is the diameter of the scene's bounding sphere. Bonds therefore break and form on screen exactly where the
 * calculation says they do.
 */
class ReactionEntity(val reaction: Reaction, targetSizeM: Float = 0.40f) : Entity() {
    private val scale: Float
    private val center: FloatArray
    private val atomEntities: List<Entity>
    private val bondKeys: List<Pair<Int, Int>>
    private val bondEntities: List<Entity>
    private val bondFrames: List<Set<Pair<Int, Int>>> = reaction.bonds.map { it.toSet() }

    init {
        setName("reaction-${reaction.id}")
        // Centre and size from a bounding sphere over ALL frames: the scene then stays inside its window
        // at every step of the reaction and whatever way it is turned (as for single molecules).
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        for (f in reaction.frames) for (p in f) {
            minX = minOf(minX, p[0]); maxX = maxOf(maxX, p[0])
            minY = minOf(minY, p[1]); maxY = maxOf(maxY, p[1])
            minZ = minOf(minZ, p[2]); maxZ = maxOf(maxZ, p[2])
        }
        center = floatArrayOf((minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f)
        var radiusA = 0.5f
        for (f in reaction.frames) for (p in f) {
            val dx = p[0] - center[0]
            val dy = p[1] - center[1]
            val dz = p[2] - center[2]
            radiusA = max(radiusA, sqrt(dx * dx + dy * dy + dz * dz) + 0.5f)
        }
        scale = targetSizeM / (2f * radiusA)

        atomEntities = reaction.atoms.mapIndexed { i, el ->
            val style = STYLES[el] ?: FALLBACK
            Entity().apply {
                setName("ratom-$i")
                val material = if (i in reaction.highlight) SharedResources.highlightMaterial else SharedResources.material(el)
                components[ModelComponent::class.java] = ModelComponent(SharedResources.sphere, material)
                components[TransformComponent::class.java]!!.setScaleVector(Vector3(style.radius * scale))
            }.also { addChild(it) }
        }
        bondKeys = reaction.bonds.flatten().toSet().toList()
        bondEntities = bondKeys.mapIndexed { k, _ ->
            Entity().apply {
                setName("rbond-$k")
                components[ModelComponent::class.java] =
                    ModelComponent(SharedResources.cylinder, SharedResources.bondMaterial)
            }.also { addChild(it) }
        }
        show(0f)
    }

    /** Places every atom and bond for a (fractional) position [t] along the path, 0..lastFrame. */
    fun show(t: Float) {
        val tt = t.coerceIn(0f, reaction.lastFrame.toFloat())
        val k = floor(tt).toInt().coerceAtMost(reaction.lastFrame - 1).coerceAtLeast(0)
        val u = tt - k
        val a = reaction.frames[k]
        val b = reaction.frames[minOf(k + 1, reaction.lastFrame)]
        val pos = Array(a.size) { i ->
            floatArrayOf(
                (a[i][0] + (b[i][0] - a[i][0]) * u - center[0]) * scale,
                (a[i][1] + (b[i][1] - a[i][1]) * u - center[1]) * scale,
                (a[i][2] + (b[i][2] - a[i][2]) * u - center[2]) * scale,
            )
        }
        atomEntities.forEachIndexed { i, e ->
            e.components[TransformComponent::class.java]!!.setPosition(Vector3(pos[i][0], pos[i][1], pos[i][2]))
        }
        // Bonds of the nearest frame: they switch at the half-way point between two images.
        val present = bondFrames[if (u < 0.5f) k else minOf(k + 1, reaction.lastFrame)]
        val radius = BOND_RADIUS_A * scale
        bondKeys.forEachIndexed { n, key ->
            val t3 = bondEntities[n].components[TransformComponent::class.java]!!
            if (key !in present) {
                t3.setScaleVector(Vector3(0f))
                return@forEachIndexed
            }
            val p = pos[key.first]
            val q = pos[key.second]
            val d = floatArrayOf(q[0] - p[0], q[1] - p[1], q[2] - p[2])
            val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            if (len < 1e-5f) return@forEachIndexed
            t3.setPosition(Vector3((p[0] + q[0]) / 2f, (p[1] + q[1]) / 2f, (p[2] + q[2]) / 2f))
            t3.setQuaternion(rotationFromYTo(floatArrayOf(d[0] / len, d[1] / len, d[2] / len)))
            t3.setScaleVector(Vector3(radius, len, radius))
        }
    }

    private fun rotationFromYTo(dir: FloatArray): Quat {
        val dot = dir[1].coerceIn(-1f, 1f)
        if (dot > 0.9999f) return Quat.identity()
        if (dot < -0.9999f) return Quat(Vector3(1f, 0f, 0f), Math.PI.toFloat())
        val axis = Vector3(dir[2], 0f, -dir[0])
        return if (abs(dir[0]) + abs(dir[2]) < 1e-6f) Quat.identity() else Quat(axis, acos(dot))
    }
}
