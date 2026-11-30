package com.matterx.moleculebench.molecule

import android.content.Context
import org.json.JSONObject

/** One atom of a PubChem 3D conformer, coordinates in ångström. */
data class Atom(val element: String, val x: Float, val y: Float, val z: Float)

/** A bond between two atom indices (0-based) with its PubChem order (1, 2 or 3). */
data class Bond(val a: Int, val b: Int, val order: Int)

/** A functional group found by outils/groupes.py, with the atom indices to light. */
data class Group(val name: String, val atoms: List<Int>)

data class Molecule(
    val id: String,
    val name: String,
    val cid: Int,
    val atoms: List<Atom>,
    val bonds: List<Bond>,
    val groups: List<Group>,
    val about: String,
)

/** Loads the molecules bundled in assets/molecules.json (source: PubChem, public domain). */
object MoleculeLibrary {
    @Volatile private var cache: List<Molecule>? = null

    fun all(context: Context): List<Molecule> =
        cache ?: synchronized(this) { cache ?: load(context).also { cache = it } }

    fun byId(context: Context, id: String): Molecule? = all(context).firstOrNull { it.id == id }

    private fun load(context: Context): List<Molecule> {
        val text = context.assets.open("molecules.json").bufferedReader().use { it.readText() }
        val array = JSONObject(text).getJSONArray("molecules")
        return List(array.length()) { i ->
            val m = array.getJSONObject(i)
            val atoms = m.getJSONArray("atoms").let { a ->
                List(a.length()) { j ->
                    val o = a.getJSONObject(j)
                    Atom(
                        o.getString("el"),
                        o.getDouble("x").toFloat(),
                        o.getDouble("y").toFloat(),
                        o.getDouble("z").toFloat(),
                    )
                }
            }
            val bonds = m.getJSONArray("bonds").let { b ->
                List(b.length()) { j ->
                    val t = b.getJSONArray(j)
                    Bond(t.getInt(0), t.getInt(1), t.getInt(2))
                }
            }
            val groups = m.optJSONArray("groups")?.let { g ->
                List(g.length()) { j ->
                    val o = g.getJSONObject(j)
                    val idx = o.getJSONArray("atoms")
                    Group(o.getString("name"), List(idx.length()) { k -> idx.getInt(k) })
                }
            } ?: emptyList()
            Molecule(
                m.getString("id"), m.getString("name"), m.getInt("cid"), atoms, bonds,
                groups, m.optString("about", ""),
            )
        }
    }
}
