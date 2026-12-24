package com.btcozum.btvault

import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import android.content.Context

@CloudstreamPlugin
class HDFilmCehennemiIsPlugin: Plugin() {
    override fun load(context: Context) {
        registerMainAPI(HDFilmCehennemiIs())
    }
}
