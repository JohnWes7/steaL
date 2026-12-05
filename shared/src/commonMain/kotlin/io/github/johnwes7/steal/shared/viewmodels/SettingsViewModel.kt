package io.github.johnwes7.steal.shared.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.johnwes7.steal.shared.config.AppLog
import io.github.johnwes7.steal.shared.models.app.AppUpdate
import io.github.johnwes7.steal.shared.models.app.LoadError
import io.github.johnwes7.steal.shared.models.settings.AppSettings
import io.github.johnwes7.steal.shared.services.AppUpdateApi
import io.github.johnwes7.steal.shared.services.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings tab 根页面的状态：当前设置（给各行的摘要用，如当前地区）和手动检查更新。
 * The state of the Settings tab's root screen: the current settings (for the rows' summaries, such as the current
 * region) and the manual update check.
 *
 * [appVersionName] 是正在运行的版本号。手动检查不管是不是本机开发版、用户有没有忽略过这个版本，有新版就提示。
 * [appVersionName] is the running version. A manual check reports any newer version, whether or not this is a
 * local development build or the user skipped that version.
 */
class SettingsViewModel(
    settingsRepository: SettingsRepository,
    private val appUpdateApi: AppUpdateApi,
    val appVersionName: String,
) : ViewModel() {

    // MARK: - 状态类型 / State types

    /**
     * 手动检查更新的状态。
     * The state of the manual update check.
     */
    sealed interface UpdateCheckState {

        /**
         * 没在检查，也没有要显示的结果。
         * Not checking, and no result to show.
         */
        data object Idle : UpdateCheckState

        /**
         * 正在检查。
         * Checking.
         */
        data object Checking : UpdateCheckState

        /**
         * 检查完了，已经是最新版（包括还没发布过正式版）。
         * Done, and this is already the latest version (including when no full release exists yet).
         */
        data object UpToDate : UpdateCheckState

        /**
         * 有比当前新的版本 [update]。
         * A version newer than the running one, [update].
         */
        data class Available(val update: AppUpdate) : UpdateCheckState

        /**
         * 检查失败，原因在 [error]。
         * The check failed; [error] says why.
         */
        data class Failed(val error: LoadError) : UpdateCheckState
    }

    // MARK: - 对外状态 / Exposed state

    /**
     * 当前的设置；`null` 表示还没读到（只在页面第一次出现的一瞬间）。
     * The current settings; `null` until they are read (only for a moment as the screen first appears).
     */
    val settings: StateFlow<AppSettings?> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = null,
    )

    private val _updateCheckState = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)

    /**
     * 手动检查更新当前的状态，界面按它显示转圈、提示和弹窗。
     * The manual update check's current state, which the UI turns into a spinner, a message or a dialog.
     */
    val updateCheckState: StateFlow<UpdateCheckState> = _updateCheckState.asStateFlow()

    // MARK: - 界面调用 / Called by the UI

    /**
     * 开始检查更新；正在检查时再调用什么也不做。
     * Starts an update check; does nothing while one is already running.
     *
     * 失败后的重试也调它。请求跑在 `viewModelScope`，切 tab 不会中断。
     * Retrying after a failure calls this too. The request runs in `viewModelScope` and survives tab switches.
     */
    fun checkForUpdates() {
        if (_updateCheckState.value is UpdateCheckState.Checking) {
            return
        }
        // 在启动协程前同步切到 Checking：连点两下时第二下已经看得到，不会发两次请求。
        // Switch to Checking synchronously before launching, so a quick second tap already sees it and sends nothing.
        _updateCheckState.value = UpdateCheckState.Checking
        viewModelScope.launch {
            updateCheckState()
        }
    }

    /**
     * 界面显示完结果（提示消失、弹窗关掉）后回到 [UpdateCheckState.Idle]；正在检查时不打断。
     * Returns to [UpdateCheckState.Idle] once the UI has shown the result (message gone, dialog closed); an
     * ongoing check is not interrupted.
     */
    fun dismissUpdateCheckResult() {
        if (_updateCheckState.value is UpdateCheckState.Checking) {
            return
        }
        _updateCheckState.value = UpdateCheckState.Idle
    }

    // MARK: - 请求 / Request

    private suspend fun updateCheckState() {
        try {
            // 1. 取最新正式版
            //    Fetch the latest full release
            val latestRelease = appUpdateApi.fetchLatestRelease()

            // 2. 没发布过正式版也算已是最新
            //    No full release yet also means up to date
            if (latestRelease == null) {
                _updateCheckState.value = UpdateCheckState.UpToDate
                return
            }

            // 3. 比当前新才算有更新
            //    Only a newer version counts as an update
            val isNewer = latestRelease.isNewerThan(appVersionName)
            if (isNewer) {
                _updateCheckState.value = UpdateCheckState.Available(update = latestRelease)
            } else {
                _updateCheckState.value = UpdateCheckState.UpToDate
            }
        } catch (cancellation: CancellationException) {
            // 取消不是失败，要原样抛出，协程才会结束。
            // A cancellation is no failure; rethrow it so the coroutine ends.
            throw cancellation
        } catch (error: Exception) {
            AppLog.appUpdate.e(error) { "手动检查更新失败 / Manual update check failed" }
            _updateCheckState.value = UpdateCheckState.Failed(error = LoadError.from(error))
        }
    }
}
