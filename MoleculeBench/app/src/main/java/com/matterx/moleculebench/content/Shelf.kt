package com.matterx.moleculebench.content

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.matterx.moleculebench.ask.AskClient
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.matterx.moleculebench.molecule.MoleculeLibrary
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

const val MOLECULE_WINDOW_ID = "MoleculeVolume"
const val MOLECULE_ID_KEY = "MOLECULE_ID"

/** The planar "shelf": one button per bundled molecule, each opening its own volumetric window. */
@Composable
fun Shelf() {
    val context = LocalContext.current
    val navigator = LocalSpatialNavigator.current
    val molecules = MoleculeLibrary.all(context)
    LaunchedEffect(Unit) { AskClient.warmUp() }
    PicoTheme {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = "Molecule Bench", fontSize = 44.sp)
            Text(
                text = "Pick a molecule from everyday life. It opens in its own 3D window: " +
                    "drag it to turn it, tap an atom to name it, open several side by side.",
                fontSize = 22.sp,
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { navigator.openWindowContainer(REACTION_WINDOW_ID, "aspirin-hydrolysis") },
            ) {
                Text(text = "Live reaction: aspirin + water (computed path, see bonds break and form)", fontSize = 22.sp)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(molecules, key = { it.id }) { molecule ->
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            // A tag per molecule: tapping the same molecule again brings its window back.
                            navigator.openWindowContainer(
                                MOLECULE_WINDOW_ID,
                                molecule.id,
                                Bundle().apply { putString(MOLECULE_ID_KEY, molecule.id) },
                            )
                        },
                    ) {
                        Text(text = molecule.name, fontSize = 22.sp)
                    }
                }
            }
            Text(text = "3D structures: PubChem (NCBI), public domain.", fontSize = 16.sp)
        }
    }
}
