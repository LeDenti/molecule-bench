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
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import kotlinx.coroutines.launch

private const val DEGREES_PER_PIXEL = 0.25f
private const val IDLE_DEGREES_PER_SECOND = 12f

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
    val scope = rememberCoroutineScope()
    val molecule = remember {
        val id = bundle?.getString(MOLECULE_ID_KEY) ?: "caffeine"
        MoleculeLibrary.byId(context, id) ?: MoleculeLibrary.all(context).first()
    }
    val entity = remember { mutableStateOf<MoleculeEntity?>(null) }
    var yaw by remember { mutableFloatStateOf(20f) }
    var pitch by remember { mutableFloatStateOf(-10f) }
    var caption by remember { mutableStateOf(molecule.about) }
    var busy by remember { mutableStateOf(false) }
    // The molecule turns slowly on its own until the user takes it in hand.
    var spinning by remember { mutableStateOf(true) }
    LaunchedEffect(spinning) {
        var last = 0L
        while (spinning) {
            withFrameNanos { now ->
                if (last != 0L) yaw += (now - last) / 1_000_000_000f * IDLE_DEGREES_PER_SECOND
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
                        val symbol = m.molecule.atoms[index].element
                        val bonded = m.molecule.bonds.count { it.a == index || it.b == index }
                        caption = "Atom ${index + 1}: ${ELEMENT_NAMES[symbol] ?: symbol} ($symbol), " +
                            "$bonded bond${if (bonded == 1) "" else "s"}."
                    }
                }.pointerInput(Unit) {
                    detectSpatialDragGesture(context, TargetEntity.any()) { drag ->
                        spinning = false
                        yaw += drag.dragAmount.x * DEGREES_PER_PIXEL
                        pitch = (pitch + drag.dragAmount.y * DEGREES_PER_PIXEL).coerceIn(-85f, 85f)
                    }
                },
                update = { _, _ ->
                    entity.value?.components?.get(TransformComponent::class.java)
                        ?.setEulerAngles(EulerAngles(roll = 0f, pitch = pitch, yaw = yaw))
                },
            ) { content, _ ->
                val m = MoleculeEntity(molecule, targetSizeM = 0.55f)
                m.components[TransformComponent::class.java]!!.apply {
                    // Lift the molecule above the caption panel at the bottom of the volume.
                    setPosition(Vector3(0f, 0.12f, 0f))
                    setEulerAngles(EulerAngles(roll = 0f, pitch = pitch, yaw = yaw))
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
                    text = "Drag to turn it · tap an atom · tap a group · ask Claude",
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
                                spinning = true
                            }) { Text(text = "Reset", fontSize = 16.sp) }
                        }
                        items(molecule.groups.indices.toList()) { i ->
                            val group = molecule.groups[i]
                            Button(onClick = {
                                light(group.atoms)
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
