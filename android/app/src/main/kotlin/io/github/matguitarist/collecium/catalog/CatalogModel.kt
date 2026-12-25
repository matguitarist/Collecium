package io.github.matguitarist.collecium.catalog

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The platforms the person plays on, and the catalog made for them. */
class CatalogModel(application: Application) : AndroidViewModel(application) {
    private val settings = application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val works = CatalogWorker.works(application).map { it.firstOrNull() }

    val state: StateFlow<CatalogState> = works.map(CatalogWorker::state)
        .stateIn(viewModelScope, SharingStarted.Eagerly, CatalogState.Idle)

    /** Read again each time a build ends. */
    val info: StateFlow<CatalogInfo?> = works.map { it?.state }.distinctUntilChanged()
        .map { CatalogDatabase.info(CatalogWorker.file(application)) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val takesAllNow = MutableStateFlow(settings.getBoolean(TAKES_ALL, true))

    /** Every platform LaunchBox knows, rather than the ones in [chosen]. */
    val takesAll: StateFlow<Boolean> = takesAllNow.asStateFlow()

    private val chosenNow = MutableStateFlow(settings.getStringSet(PLATFORMS, null).orEmpty().mapNotNull(Platform::named).toSet())
    val chosen: StateFlow<Set<Platform>> = chosenNow.asStateFlow()

    private val isSetUpNow = MutableStateFlow(settings.getBoolean(SET_UP, false))
    val isSetUp: StateFlow<Boolean> = isSetUpNow.asStateFlow()

    fun takeAll(all: Boolean) {
        takesAllNow.value = all
        settings.edit { putBoolean(TAKES_ALL, all) }
    }

    fun toggle(platform: Platform) = choose(chosenNow.value.let { if (platform in it) it - platform else it + platform })

    fun choose(platforms: Set<Platform>) {
        chosenNow.value = platforms
        settings.edit { putStringSet(PLATFORMS, platforms.map { it.catalogName }.toSet()) }
    }

    fun finishSetup() {
        isSetUpNow.value = true
        settings.edit { putBoolean(SET_UP, true) }
    }

    /** True on mobile data, and other networks that count what's used. With no network at all, there's nothing to ask. */
    fun asksBeforeDownloading(): Boolean {
        val network = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        return network.activeNetwork != null && network.isActiveNetworkMetered
    }

    fun download(onMobileData: Boolean = false) = CatalogWorker.start(
        getApplication(), if (takesAllNow.value) CatalogScope.Everything else CatalogScope.Only(chosenNow.value), onMobileData,
    )

    fun cancel() = CatalogWorker.cancel(getApplication())

    private companion object {
        const val PLATFORMS = "platforms"
        const val TAKES_ALL = "takesAll"
        const val SET_UP = "wizardDone"
    }
}
