package com.matterx.moleculebench.reaction

import android.content.Context
import org.json.JSONObject

/**
 * A reaction path computed offline (GFN2-xTB + climbing-image NEB, see outils/reaction_aspirine.py).
 * Every frame holds the same atoms in the same order, so each atom can be animated from frame to frame.
 */
class Reaction(
    val id: String,
    val name: String,
    val method: String,
    val note: String,
    val atoms: List<String>,
    /** frames[k][i] = (x, y, z) of atom i in frame k, ångström. */
    val frames: List<List<FloatArray>>,
    /** bonds[k] = pairs of atom indices bonded in frame k (from distances, so they break and form). */
    val bonds: List<List<Pair<Int, Int>>>,
    val energyKcal: List<Float>,
    val peakIndex: Int,
    val highlight: List<Int>,
) {
    val lastFrame: Int get() = frames.size - 1

    companion object {
        fun load(context: Context, asset: String): Reaction {
            val o = JSONObject(context.assets.open(asset).bufferedReader().use { it.readText() })
            val atoms = o.getJSONArray("atoms").let { a -> List(a.length()) { a.getString(it) } }
            val frames = o.getJSONArray("frames").let { fs ->
                List(fs.length()) { k ->
                    val f = fs.getJSONArray(k)
                    List(f.length()) { i ->
                        val p = f.getJSONArray(i)
                        floatArrayOf(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat())
                    }
                }
            }
            val bonds = o.getJSONArray("bonds").let { bs ->
                List(bs.length()) { k ->
                    val b = bs.getJSONArray(k)
                    List(b.length()) { j -> b.getJSONArray(j).let { it.getInt(0) to it.getInt(1) } }
                }
            }
            val energy = o.getJSONArray("energy_kcal").let { e -> List(e.length()) { e.getDouble(it).toFloat() } }
            val highlight = o.getJSONArray("highlight").let { h -> List(h.length()) { h.getInt(it) } }
            return Reaction(
                o.getString("id"), o.getString("name"), o.getString("method"), o.getString("note"),
                atoms, frames, bonds, energy, o.getInt("peak_index"), highlight,
            )
        }
    }
}
