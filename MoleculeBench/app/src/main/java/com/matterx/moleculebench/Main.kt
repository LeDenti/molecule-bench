package com.matterx.moleculebench

import androidx.compose.ui.unit.dp
import com.matterx.moleculebench.content.MOLECULE_WINDOW_ID
import com.matterx.moleculebench.content.MOLECULE_WINDOW_SIZE_DP
import com.matterx.moleculebench.content.MoleculeVolume
import com.matterx.moleculebench.content.REACTION_WINDOW_ID
import com.matterx.moleculebench.content.REACTION_WINDOW_SIZE_DP
import com.matterx.moleculebench.content.ReactionVolume
import com.matterx.moleculebench.content.Shelf
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        // Planar shelf, opened at launch (declared in AndroidManifest.xml).
        DefaultWindowContainer {
            PicoTheme { Shelf() }
        }
        // One volumetric window per opened molecule.
        WindowContainer(
            MOLECULE_WINDOW_ID,
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(
                width = MOLECULE_WINDOW_SIZE_DP.dp,
                height = MOLECULE_WINDOW_SIZE_DP.dp,
                depth = MOLECULE_WINDOW_SIZE_DP.dp,
            ),
        ) {
            MoleculeVolume(this.bundle)
        }
        // A computed reaction path, played live.
        WindowContainer(
            REACTION_WINDOW_ID,
            form = Form.Volumetric,
            defaultSize = WindowContainerSize(
                width = REACTION_WINDOW_SIZE_DP.dp,
                height = REACTION_WINDOW_SIZE_DP.dp,
                depth = REACTION_WINDOW_SIZE_DP.dp,
            ),
        ) {
            ReactionVolume()
        }
    }
