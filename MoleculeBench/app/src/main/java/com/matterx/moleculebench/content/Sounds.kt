package com.matterx.moleculebench.content

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.matterx.moleculebench.R

/** Two short sounds made for the app (outils/sons.py): a soft pop on a tap, a chime when Claude answers. */
object Sounds {
    private var pool: SoundPool? = null
    private var pop = 0
    private var chime = 0

    fun init(context: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        pop = p.load(context.applicationContext, R.raw.pop, 1)
        chime = p.load(context.applicationContext, R.raw.chime, 1)
        pool = p
    }

    fun pop() {
        pool?.play(pop, 0.7f, 0.7f, 1, 0, 1f)
    }

    fun chime() {
        pool?.play(chime, 0.6f, 0.6f, 1, 0, 1f)
    }
}
