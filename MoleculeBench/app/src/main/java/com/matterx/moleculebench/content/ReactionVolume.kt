package com.matterx.moleculebench.content

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matterx.moleculebench.reaction.Reaction
import com.matterx.moleculebench.reaction.ReactionEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlin.math.roundToInt

const val REACTION_WINDOW_ID = "ReactionVolume"
const val REACTION_WINDOW_SIZE_DP = 1000
/** Diameter of the reaction scene's bounding sphere, in metres. */
private const val REACTION_SIZE_M = 0.40f
/** Gaps kept to the back panel and to the top of the window, in metres. */
private const val REACTION_BACK_GAP_M = 0.03f
private const val REACTION_TOP_GAP_M = 0.02f
private const val FRAMES_PER_SECOND = 2.2f
private const val DEGREES_PER_PIXEL_R = 0.25f

/**
 * A live reaction in a volumetric window: atoms move along the path computed with GFN2-xTB,
 * bonds break and form, and the energy curve below follows the same position. Press Play, or drag
 * along the curve to move through the reaction by hand.
 */
@Composable
fun ReactionVolume() {
    val context = LocalContext.current
    remember { Sounds.init(context) }
    val reaction = remember { Reaction.load(context, "reaction_aspirin.json") }
    val entity = remember { mutableStateOf<ReactionEntity?>(null) }
    var t by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var yaw by remember { mutableFloatStateOf(25f) }
    var pitch by remember { mutableFloatStateOf(-10f) }
    val last = reaction.lastFrame.toFloat()
    // Same placement as single molecules: against the back panel (with room to turn without crossing it)
    // and just under the top of the (cubic) window, both computed from the window's real size.
    val converter = LocalPhysicalLengthConverter.current
    val halfM = remember(converter) { converter.dpToLength(REACTION_WINDOW_SIZE_DP.dp, LengthUnit.Meters) / 2f }
    val liftM = halfM - REACTION_SIZE_M / 2f - REACTION_TOP_GAP_M
    val backM = -halfM + REACTION_SIZE_M / 2f + REACTION_BACK_GAP_M

    LaunchedEffect(playing) {
        var before = 0L
        while (playing) {
            withFrameNanos { now ->
                if (before != 0L) t += (now - before) / 1_000_000_000f * FRAMES_PER_SECOND
                before = now
            }
            if (t >= last) {
                t = last
                playing = false
            }
        }
    }

    val k = t.roundToInt().coerceIn(0, reaction.lastFrame)
    val energy = reaction.energyKcal[k]
    val caption = stageText(reaction, t)

    PicoTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            SpatialView(
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectSpatialDragGesture(context, TargetEntity.any()) { drag ->
                        yaw += drag.dragAmount.x * DEGREES_PER_PIXEL_R
                        pitch = (pitch + drag.dragAmount.y * DEGREES_PER_PIXEL_R).coerceIn(-85f, 85f)
                    }
                },
                update = { _, _ ->
                    entity.value?.let { e ->
                        e.show(t)
                        e.components[TransformComponent::class.java]
                            ?.setEulerAngles(EulerAngles(roll = 0f, pitch = pitch, yaw = yaw))
                    }
                },
            ) { content, _ ->
                val e = ReactionEntity(reaction, targetSizeM = REACTION_SIZE_M)
                e.components[TransformComponent::class.java]!!.apply {
                    setPosition(Vector3(0f, liftM, backM))
                    setEulerAngles(EulerAngles(roll = 0f, pitch = pitch, yaw = yaw))
                }
                content.addEntity(e)
                entity.value = e
            }
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(18.dp).widthIn(max = 900.dp)
                    .background(Color(0xD91B1D24), RoundedCornerShape(22.dp))
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = reaction.name, fontSize = 26.sp, color = Color.White)
                Text(text = caption, fontSize = 18.sp, color = Color(0xFFE6E6E6))
                EnergyCurve(reaction, t, onScrub = { playing = false; t = it })
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        if (t >= last) t = 0f
                        playing = !playing
                        Sounds.pop()
                    }) { Text(text = if (playing) "Pause" else "Play", fontSize = 17.sp) }
                    Button(onClick = { playing = false; t = reaction.peakIndex.toFloat() }) {
                        Text(text = "Top of the hill", fontSize = 17.sp)
                    }
                    Button(onClick = { playing = false; t = 0f }) { Text(text = "Start", fontSize = 17.sp) }
                    Text(
                        text = "Energy: ${"%+.1f".format(energy)} kcal/mol",
                        fontSize = 18.sp,
                        color = Color(0xFFFF8FD0),
                    )
                }
                Text(
                    text = "Computed path: ${reaction.method}. ${reaction.note}",
                    fontSize = 12.sp,
                    color = Color(0xFF9FA4AE),
                )
            }
        }
    }
}

/** Energy along the path; the pink dot follows the reaction. Drag or tap on it to move through the reaction. */
@Composable
private fun EnergyCurve(reaction: Reaction, t: Float, onScrub: (Float) -> Unit) {
    val e = reaction.energyKcal
    val top = (e.maxOrNull() ?: 1f).coerceAtLeast(1f)
    val bottom = minOf(0f, e.minOrNull() ?: 0f)
    val last = reaction.lastFrame.toFloat()
    Canvas(
        modifier = Modifier.fillMaxWidth().height(130.dp)
            .background(Color(0xFF111318), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    onScrub((change.position.x / size.width * last).coerceIn(0f, last))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { p -> onScrub((p.x / size.width * last).coerceIn(0f, last)) }
            },
    ) {
        val pad = 12f
        fun x(i: Float) = pad + i / last * (size.width - 2 * pad)
        fun y(v: Float) = size.height - pad - (v - bottom) / (top - bottom) * (size.height - 2 * pad)
        val path = Path()
        e.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(0f), y(v)) else path.lineTo(x(i.toFloat()), y(v)) }
        drawLine(Color(0xFF3A3F4B), Offset(pad, y(0f)), Offset(size.width - pad, y(0f)), strokeWidth = 2f)
        drawPath(path, Color(0xFFB9C3D6), style = Stroke(width = 5f))
        val k = t.toInt().coerceIn(0, reaction.lastFrame - 1)
        val u = t - k
        val v = e[k] + (e[minOf(k + 1, reaction.lastFrame)] - e[k]) * u
        drawCircle(Color(0xFFFF38B8), radius = 14f, center = Offset(x(t), y(v)))
    }
}

/** Words for where we are on the path, driven by the computed bond events, not by a fixed script. */
private fun stageText(r: Reaction, t: Float): String {
    val k = t.roundToInt().coerceIn(0, r.lastFrame)
    val peak = r.peakIndex
    val barrier = r.energyKcal[peak]
    val net = r.energyKcal.last()
    return when {
        k == 0 -> "Aspirin and one water molecule. The water's oxygen (pink) faces the ester carbon. Press Play or drag along the curve."
        k < peak - 1 -> "The water closes in on the ester carbon. Energy climbs: the atoms are being pushed into an awkward shape."
        k <= peak -> "Top of the hill, ${"%.1f".format(barrier)} kcal/mol: the water's oxygen bonds to the carbon while the ester C–O bond breaks."
        k < r.lastFrame - 2 -> "A hydrogen jumps from the old water to the phenol oxygen. The energy falls back down."
        else -> "Salicylic acid + acetic acid: the vinegar smell of old aspirin. Net change: ${"%+.1f".format(net)} kcal/mol."
    }
}
