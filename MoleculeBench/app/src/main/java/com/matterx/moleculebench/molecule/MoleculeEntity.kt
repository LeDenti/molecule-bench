package com.matterx.moleculebench.molecule

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.sqrt

/** Ball-and-stick style: atom radius in ångström, CPK-like colours. */
internal data class ElementStyle(val radius: Float, val color: Color4)

internal val STYLES = mapOf(
    "H" to ElementStyle(0.25f, Color4(0.92f, 0.92f, 0.92f, 1f)),
    "C" to ElementStyle(0.38f, Color4(0.25f, 0.25f, 0.27f, 1f)),
    "N" to ElementStyle(0.36f, Color4(0.20f, 0.35f, 0.95f, 1f)),
    "O" to ElementStyle(0.35f, Color4(0.90f, 0.15f, 0.12f, 1f)),
    "S" to ElementStyle(0.45f, Color4(0.95f, 0.80f, 0.15f, 1f)),
    "P" to ElementStyle(0.45f, Color4(1.00f, 0.50f, 0.00f, 1f)),
    "F" to ElementStyle(0.32f, Color4(0.55f, 0.90f, 0.30f, 1f)),
    "Cl" to ElementStyle(0.42f, Color4(0.15f, 0.85f, 0.20f, 1f)),
)
internal val FALLBACK = ElementStyle(0.40f, Color4(0.85f, 0.40f, 0.85f, 1f))
internal const val BOND_RADIUS_A = 0.09f
private const val MULTI_BOND_OFFSET_A = 0.13f

/**
 * Meshes, materials and hit shapes are created once for the whole app at unit size and shared by every
 * molecule; each atom or bond only sets its own transform. Creating these resources is what costs time
 * on the device (about 300 ms each on the emulator), so sharing them keeps window opening fast.
 */
internal object SharedResources {
    // Every shared resource is made global: without toGlobal() the SDK releases a resource as soon as no
    // live component holds it (a window closing, or the only pink atom being switched back), and the next
    // ModelComponent built with it crashes with "closed PhysicallyBasedMaterial".
    val sphere: MeshResource by lazy { MeshResource.createSphere(1f).apply { toGlobal() } }
    val cylinder: MeshResource by lazy { MeshResource.createCylinder(1f, 1f).apply { toGlobal() } }
    val hitSphere: ShapeResource by lazy { ShapeResource.createSphere(1.3f).apply { toGlobal() } }
    val physics: PhysicsMaterialResource by lazy { PhysicsMaterialResource().apply { toGlobal() } }
    private val hitSpheresM = HashMap<Int, ShapeResource>()
    private val elementMaterials = HashMap<String, PhysicallyBasedMaterial>()

    /** A hit sphere already sized in metres (cached to the millimetre), for entities that carry no scale. */
    fun hitSphereM(radiusM: Float): ShapeResource {
        val mm = (radiusM * 1000f).toInt().coerceAtLeast(1)
        return hitSpheresM.getOrPut(mm) { ShapeResource.createSphere(mm / 1000f).apply { toGlobal() } }
    }

    val bondMaterial: PhysicallyBasedMaterial by lazy {
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.70f, 0.70f, 0.72f, 1f))
            setRoughness(0.5f)
            toGlobal()
        }
    }
    val highlightMaterial: PhysicallyBasedMaterial by lazy {
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(1.0f, 0.22f, 0.72f, 1f))
            setRoughness(0.2f)
            toGlobal()
        }
    }

    fun material(element: String): PhysicallyBasedMaterial = elementMaterials.getOrPut(element) {
        PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor((STYLES[element] ?: FALLBACK).color)
            setRoughness(0.35f)
            toGlobal()
        }
    }
}

/**
 * Builds a molecule as one root entity whose children are atom spheres and bond cylinders.
 * Coordinates are centred on the molecule's centroid and scaled so its bounding sphere has diameter [targetSizeM].
 * Atom children are named "atom-<index>" so later features (highlighting) can find them.
 */
class MoleculeEntity(val molecule: Molecule, targetSizeM: Float = 0.32f) : Entity() {
    val scaleMPerA: Float
    private val atomEntities = ArrayList<Entity>()
    private val atomMeshes = ArrayList<Entity>()
    private val atomPinks = ArrayList<Entity>()
    private val highlighted = HashSet<Int>()

    init {
        setName("molecule-${molecule.id}")
        val cx = molecule.atoms.map { it.x }.average().toFloat()
        val cy = molecule.atoms.map { it.y }.average().toFloat()
        val cz = molecule.atoms.map { it.z }.average().toFloat()
        // Bounding sphere (farthest atom from the centroid, plus room for the atom ball): the molecule
        // then stays inside its window whatever way it is turned. An axis-aligned box did not: a long
        // molecule turned on its diagonal stuck out of the volume.
        var radiusA = 0.5f
        for (a in molecule.atoms) {
            val dx = a.x - cx
            val dy = a.y - cy
            val dz = a.z - cz
            radiusA = max(radiusA, kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) + 0.5f)
        }
        scaleMPerA = targetSizeM / (2f * radiusA)

        val startNs = System.nanoTime()
        molecule.atoms.forEachIndexed { i, atom ->
            val style = STYLES[atom.element] ?: FALLBACK
            // The atom itself carries no scale: its hit sphere is sized in metres, so the hit area is right
            // whether or not collision shapes follow the transform scale. The visible ball is a scaled child.
            val radiusM = style.radius * scaleMPerA
            val mesh = Entity().apply {
                setName("atom-$i-mesh")
                components[ModelComponent::class.java] =
                    ModelComponent(SharedResources.sphere, SharedResources.material(atom.element))
                components[TransformComponent::class.java]!!.setScaleVector(Vector3(radiusM))
            }
            // The pink ball is built once and only shown or hidden. Swapping ModelComponents instead would
            // let the SDK release a material no other entity holds, and the next swap would then crash with
            // "closed PhysicallyBasedMaterial" (seen when tapping the same atom twice).
            val pink = Entity().apply {
                setName("atom-$i-pink")
                components[ModelComponent::class.java] =
                    ModelComponent(SharedResources.sphere, SharedResources.highlightMaterial)
                components[TransformComponent::class.java]!!.setScaleVector(Vector3(radiusM * 1.02f))
                enabled = false
            }
            val atomEntity = Entity().apply {
                setName("atom-$i")
                components[TransformComponent::class.java]!!.setPosition(
                    Vector3((atom.x - cx) * scaleMPerA, (atom.y - cy) * scaleMPerA, (atom.z - cz) * scaleMPerA)
                )
                // Makes the atom hittable by gaze/hand/ray for tap and drag gestures.
                components.set(InteractableComponent())
                // Lights the atom under the gaze, hand ray or mouse, so the user sees what a tap will hit.
                components.set(HoverEffectComponent())
                components.set(
                    CollisionComponent(
                        collisionShape = listOf(SharedResources.hitSphereM(radiusM * 1.3f)),
                        physicsMaterial = SharedResources.physics,
                    )
                )
                addChild(mesh)
                addChild(pink)
            }
            atomMeshes.add(mesh)
            atomPinks.add(pink)
            atomEntities.add(atomEntity)
            addChild(atomEntity)
        }
        val bondRadiusM = BOND_RADIUS_A * scaleMPerA
        molecule.bonds.forEachIndexed { k, bond ->
            val p = molecule.atoms[bond.a]
            val q = molecule.atoms[bond.b]
            val start = floatArrayOf(p.x - cx, p.y - cy, p.z - cz)
            val end = floatArrayOf(q.x - cx, q.y - cy, q.z - cz)
            val d = floatArrayOf(end[0] - start[0], end[1] - start[1], end[2] - start[2])
            val length = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            if (length < 1e-4f) return@forEachIndexed
            val dir = floatArrayOf(d[0] / length, d[1] / length, d[2] / length)
            val rotation = rotationFromYTo(dir)
            val side = perpendicular(dir)
            val offsets = when (bond.order) {
                2 -> listOf(-0.5f, 0.5f)
                3 -> listOf(-1f, 0f, 1f)
                else -> listOf(0f)
            }
            offsets.forEachIndexed { n, o ->
                val shift = o * MULTI_BOND_OFFSET_A
                val mid = Vector3(
                    ((start[0] + end[0]) / 2f + side[0] * shift) * scaleMPerA,
                    ((start[1] + end[1]) / 2f + side[1] * shift) * scaleMPerA,
                    ((start[2] + end[2]) / 2f + side[2] * shift) * scaleMPerA,
                )
                val thin = if (offsets.size > 1) 0.6f else 1f
                addChild(Entity().apply {
                    setName("bond-$k-$n")
                    components[ModelComponent::class.java] = ModelComponent(SharedResources.cylinder, SharedResources.bondMaterial)
                    components[TransformComponent::class.java]!!.apply {
                        setPosition(mid)
                        setQuaternion(rotation)
                        setScaleVector(Vector3(bondRadiusM * thin, length * scaleMPerA, bondRadiusM * thin))
                    }
                })
            }
        }
        logBuild(startNs)
    }

    private fun logBuild(startNs: Long) {
        android.util.Log.i("MoleculeBench", "built ${molecule.id}: ${molecule.atoms.size} atoms, " +
            "${molecule.bonds.size} bonds in ${(System.nanoTime() - startNs) / 1_000_000} ms")
    }

    /** Index of the atom entity, or -1 if [entity] is not one of this molecule's atoms. */
    fun atomIndexOf(entity: Entity?): Int = if (entity == null) -1 else atomEntities.indexOf(entity)

    /** Lights the given atoms in bright pink (no element uses that colour); indices outside the molecule are ignored. */
    fun highlight(indices: Collection<Int>) {
        clearHighlight()
        for (i in indices) {
            if (i !in atomEntities.indices) continue
            atomMeshes[i].enabled = false
            atomPinks[i].enabled = true
            highlighted.add(i)
        }
    }

    fun clearHighlight() {
        for (i in highlighted) {
            atomPinks[i].enabled = false
            atomMeshes[i].enabled = true
        }
        highlighted.clear()
    }

    private fun abs(v: Float) = if (v < 0) -v else v

    /** Quaternion rotating the +Y axis onto the unit vector [dir]. */
    private fun rotationFromYTo(dir: FloatArray): Quat {
        val dot = dir[1].coerceIn(-1f, 1f)
        if (dot > 0.9999f) return Quat.identity()
        if (dot < -0.9999f) return Quat(Vector3(1f, 0f, 0f), Math.PI.toFloat())
        // axis = Y x dir = (dir.z, 0, -dir.x)
        return Quat(Vector3(dir[2], 0f, -dir[0]), acos(dot))
    }

    /** Any unit vector perpendicular to [dir], used to spread double and triple bonds. */
    private fun perpendicular(dir: FloatArray): FloatArray {
        val ref = if (abs(dir[1]) < 0.9f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
        val c = floatArrayOf(
            dir[1] * ref[2] - dir[2] * ref[1],
            dir[2] * ref[0] - dir[0] * ref[2],
            dir[0] * ref[1] - dir[1] * ref[0],
        )
        val n = sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2])
        return floatArrayOf(c[0] / n, c[1] / n, c[2] / n)
    }
}
