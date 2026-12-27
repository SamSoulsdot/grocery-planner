package it.groceryplanner.app.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class ThemeChoice(val label: String) { SYSTEM("Come il telefono"), LIGHT("Chiaro"), DARK("Scuro") }

/** Impostazioni di questo telefono, mai sincronizzate. */
class Preferences(private val settings: SettingDao) {
    val theme: Flow<ThemeChoice> = settings.observe(THEME).distinctUntilChanged()
        .map { name -> ThemeChoice.entries.firstOrNull { it.name == name } ?: ThemeChoice.SYSTEM }

    suspend fun setTheme(choice: ThemeChoice) = settings.put(SettingRow(THEME, choice.name))

    /** Account a cui appartengono i documenti sul telefono; null se non sono mai stati sincronizzati. */
    val owner: Flow<String?> = settings.observe(OWNER).distinctUntilChanged()

    suspend fun owner(): String? = settings.get(OWNER)

    suspend fun setOwner(userId: String?) = if (userId == null) settings.remove(OWNER) else settings.put(SettingRow(OWNER, userId))

    /** Ultima sincronizzazione riuscita, in millisecondi. */
    val lastSync: Flow<Long?> = settings.observe(LAST_SYNC).distinctUntilChanged().map { it?.toLongOrNull() }
    val lastError: Flow<String?> = settings.observe(LAST_ERROR).distinctUntilChanged()

    suspend fun syncSucceeded(at: Long) {
        settings.put(SettingRow(LAST_SYNC, at.toString()))
        settings.remove(LAST_ERROR)
    }

    suspend fun syncFailed(message: String) = settings.put(SettingRow(LAST_ERROR, message))

    suspend fun forgetSync() {
        settings.remove(LAST_SYNC)
        settings.remove(LAST_ERROR)
    }

    private companion object {
        const val THEME = "theme"
        const val OWNER = "owner"
        const val LAST_SYNC = "last_sync"
        const val LAST_ERROR = "last_error"
    }
}
