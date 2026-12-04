package com.matterx.moleculebench.content

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matterx.moleculebench.ask.AskClient
import com.matterx.moleculebench.molecule.ELEMENT_NAMES
import com.matterx.moleculebench.molecule.MoleculeEntity
import com.matterx.moleculebench.molecule.MoleculeLibrary
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.geometry.RotationAxis3D
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialRotateGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialScaleGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.launch

private const val DEGREES_PER_PIXEL = 0.25f
/** Width, height and depth of a molecule window, in dp (used by Main.kt too). */
const val MOLECULE_WINDOW_SIZE_DP = 900
/** Diameter of the molecule's bounding sphere at zoom 1, in metres. */
private const val MOLECULE_SIZE_M = 0.40f
/** Gap kept between the top of the molecule and the top of the window, in metres. */
private const val TOP_GAP_M = 0.02f
/** Gap kept between the back of the molecule and the window's back panel, in metres. */
private const val BACK_GAP_M = 0.03f
private const val IDLE_DEGREES_PER_SECOND = 12f
private const val MIN_ZOOM = 0.4f
private const val MAX_ZOOM = 2.5f
private val AXIS_X = Vector3(1f, 0f, 0f)
private val AXIS_Y = Vector3(0f, 1f, 0f)

/** A turn of [degrees] around [axis], as a quaternion. */
private fun turn(axis: Vector3, degrees: Float) = Quat(axis, Math.toRadians(degrees.toDouble()).toFloat())

/** Questions offered as buttons: no keyboard needed in a headset. */
private val QUESTIONS = listOf(
    "Which part does the main job?",
    "What makes it behave like it does?",
    "Where could it form hydrogen bonds?",
)

/**
 * A volumetric window holding one molecule.
 * Drag to turn it, tap an atom to name it, tap a group to light it, or ask Claude: its answer lights
 * the atoms it talks about.
 */
@Composable
fun MoleculeVolume(bundle: Bundle?) {
    val context = LocalContext.current
    remember { Sounds.init(context) }
    // 3D content is centred in the window's depth while the panel and caption sit at the back, so a
    // molecule at z = 0 floated about 0.4 m in front of its panel when seen from the side. Push it back
    // until its bounding sphere nearly touches the panel; a bigger zoom brings it forward again.
    val converter = LocalPhysicalLengthConverter.current
    val halfDepthM = remember(converter) {
        converter.dpToLength(MOLECULE_WINDOW_SIZE_DP.dp, LengthUnit.Meters) / 2f
    }
    // The window is a cube, so its half-height equals its half-depth. Put the top of the bounding sphere
    // just under the top of the window: at y = 0.17 m a standing caffeine stuck out by about 5 cm.
    val liftM = halfDepthM - MOLECULE_SIZE_M / 2f - TOP_GAP_M
    val scope = rememberCoroutineScope()
    val molecule = remember {
        val id = bundle?.getString(MOLECULE_ID_KEY) ?: "caffeine"
        MoleculeLibrary.byId(context, id) ?: MoleculeLibrary.all(context).first()
    }
    val entity = remember { mutableStateOf<MoleculeEntity?>(null) }
    // Orientation as a quaternion, so turns, flips and twists compose without gimbal lock.
    // Each gesture turns the molecule around a fixed axis of the room (pre-multiplication).
    var orientation by remember { mutableStateOf(turn(AXIS_Y, 20f) * turn(AXIS_X, -10f)) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var caption by remember { mutableStateOf(molecule.about) }
    var busy by remember { mutableStateOf(false) }
    // The molecule turns slowly on its own until the user takes it in hand.
    var spinning by remember { mutableStateOf(true) }
    LaunchedEffect(spinning) {
        var last = 0L
        while (spinning) {
            withFrameNanos { now ->
                if (last != 0L) orientation = (turn(AXIS_Y, (now - last) / 1_000_000_000f * IDLE_DEGREES_PER_SECOND) * orientation).normalize()
                last = now
            }
        }
    }

    fun light(atoms: List<Int>) {
        entity.value?.highlight(atoms)
    }

    PicoTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            SpatialView(
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectSpatialTapGesture(context, TargetEntity.any()) { tap ->
                        val m = entity.value ?: return@detectSpatialTapGesture
                        val index = m.atomIndexOf(tap.targetEntity)
                        if (index < 0) return@detectSpatialTapGesture
                        spinning = false
                        m.highlight(listOf(index))
                        Sounds.pop()
                        val symbol = m.molecule.atoms[index].element
                        val bonded = m.molecule.bonds.count { it.a == index || it.b == index }
                        caption = "Atom ${index + 1}: ${ELEMENT_NAMES[symbol] ?: symbol} ($symbol), " +
                            "$bonded bond${if (bonded == 1) "" else "s"}."
                    }
                }.pointerInput(Unit) {
                    detectSpatialDragGesture(context, TargetEntity.any()) { drag ->
                        spinning = false
                        orientation = (turn(AXIS_Y, drag.dragAmount.x * DEGREES_PER_PIXEL) *
                            turn(AXIS_X, drag.dragAmount.y * DEGREES_PER_PIXEL) * orientation).normalize()
                    }
                }.pointerInput(Unit) {
                    // Twist with two hands: the molecule spins around the axis pointing at the viewer.
                    detectSpatialRotateGesture(context, TargetEntity.any(), RotationAxis3D.Z) { twist ->
                        spinning = false
                        orientation = (twist.rotation.toQuaternion() * orientation).normalize()
                    }
                }.pointerInput(Unit) {
                    // Pinch with two hands: grow or shrink the molecule.
                    detectSpatialScaleGesture(context, TargetEntity.any()) { pinch ->
                        zoom = (zoom * pinch.scaleValue).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    }
                },
                update = { _, _ ->
                    entity.value?.components?.get(TransformComponent::class.java)?.apply {
                        setPosition(Vector3(0f, liftM, -halfDepthM + MOLECULE_SIZE_M / 2f * zoom + BACK_GAP_M))
                        setQuaternion(orientation)
                        setScaleVector(Vector3(zoom))
                    }
                },
            ) { content, _ ->
                val m = MoleculeEntity(molecule, targetSizeM = MOLECULE_SIZE_M)
                m.components[TransformComponent::class.java]!!.apply {
                    // Lift the molecule above the caption panel at the bottom of the volume.
                    setPosition(Vector3(0f, liftM, -halfDepthM + MOLECULE_SIZE_M / 2f * zoom + BACK_GAP_M))
                    setQuaternion(orientation)
                    setScaleVector(Vector3(zoom))
                }
                content.addEntity(m)
                entity.value = m
            }
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp).widthIn(max = 860.dp)
                    .background(Color(0xD91B1D24), RoundedCornerShape(22.dp))
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(text = molecule.name, fontSize = 32.sp, color = Color.White)
                Text(
                    text = "Drag to turn it · twist or pinch with two hands · tap an atom · tap a group · ask Claude",
                    fontSize = 14.sp,
                    color = Color(0xFF9FA4AE),
                )
                Text(text = caption, fontSize = 19.sp, color = Color(0xFFE6E6E6))
                if (molecule.groups.isNotEmpty()) {
                    // Number repeated groups ("Carboxylic acid 1", "… 2") so each button is distinct.
                    val labels = remember(molecule.id) {
                        val total = molecule.groups.groupingBy { it.name }.eachCount()
                        val seen = HashMap<String, Int>()
                        molecule.groups.map { g ->
                            if ((total[g.name] ?: 0) > 1) {
                                val n = (seen[g.name] ?: 0) + 1
                                seen[g.name] = n
                                "${g.name} $n"
                            } else g.name
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Button(onClick = {
                                entity.value?.clearHighlight()
                                caption = molecule.about
                                zoom = 1f
                                spinning = true
                            }) { Text(text = "Reset", fontSize = 16.sp) }
                        }
                        items(molecule.groups.indices.toList()) { i ->
                            val group = molecule.groups[i]
                            Button(onClick = {
                                light(group.atoms)
                                Sounds.pop()
                                caption = "${labels[i]}: ${group.atoms.size} atoms lit."
                            }) { Text(text = labels[i], fontSize = 16.sp) }
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(QUESTIONS) { question ->
                        Button(onClick = {
                            if (busy) return@Button
                            if (!AskClient.enabled) {
                                caption = "Offline: ${molecule.about}"
                                return@Button
                            }
                            busy = true
                            caption = "Asking Claude: \"$question\"…"
                            scope.launch {
                                AskClient.ask(molecule.id, question)
                                    .onSuccess { answer ->
                                        light(answer.atoms)
                                        Sounds.chime()
                                        caption = answer.text
                                    }
                                    .onFailure { caption = "No answer (${it.message}). ${molecule.about}" }
                                busy = false
                            }
                        }) { Text(text = "Ask: $question", fontSize = 16.sp) }
                    }
                }
                Text(
                    text = "Chemistry for learning only, not medical advice.",
                    fontSize = 13.sp,
                    color = Color(0xFFAAAAAA),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
